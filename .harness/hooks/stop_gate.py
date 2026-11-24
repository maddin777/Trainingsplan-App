"""Stop: Sensor-Gate + Ausgaenge.

Greift nur bei aktivem Vertrag und nur, wenn seit dem letzten gruenen Lauf
etwas geaendert wurde. Dann laufen die Checks (Vertrag 'checks', sonst
config 'checks'):

  gruen                          -> Stopp erlaubt (einmal pro Sitzung Erinnerung,
                                    PROGRESS.md zu pflegen)
  rot                            -> Stopp blockiert, Fehlerausgabe geht an Claude
  gleicher Fehler N-mal (def. 2) -> Stopp erlaubt, Eintrag unter 'Blockiert',
                                    Meldung an den Nutzer (Eskalation)
  Budget (gate_versuche_max)     -> dito
"""
import os
import signal
import subprocess
import time

from common import (HARNESS, PROGRESS_FILE, as_list, append_blocked, contract_active, emit,
                    load_config, load_state, now_str, parse_contract, pending_halt, read_input,
                    save_state, signature, ROOT)

inp = read_input()
contract = parse_contract()
if not contract_active(contract):
    raise SystemExit(0)

cfg = load_config()
state = load_state()
sid = str(inp.get("session_id") or "")

halt = pending_halt(contract, state)
if halt is not None:
    # Haltepunkt: Anhalten ist hier gewollt - keine Checks, keine Zaehler.
    emit({"systemMessage": "Harness-Haltepunkt nach Einheit %d. Zum Weitermachen mit 'weiter' "
                           "(oder ja/ok/passt/los) antworten - oder Korrekturen schreiben." % halt})
    raise SystemExit(0)

if not inp.get("stop_hook_active"):
    state["gate_blocks"] = 0


def block(reason):
    save_state(state)
    emit({"decision": "block", "reason": reason})
    raise SystemExit(0)


def escalate(why, detail):
    append_blocked("- [%s] Harness-Stopp: %s. %s" % (now_str(), why, detail))
    state["same_count"] = 0
    state["gate_blocks"] = 0
    state["last_sig"] = None
    state["dirty"] = False
    state["last_red"] = True
    save_state(state)
    emit({"systemMessage": "Harness-Stopp: %s. Eintrag unter 'Blockiert' in .harness/PROGRESS.md - "
                           "bitte entscheiden, wie es weitergeht." % why})
    raise SystemExit(0)


checks = as_list(contract.get("checks")) or as_list(cfg.get("checks"))
if not checks:
    if state.get("warned_no_checks") != sid:
        state["warned_no_checks"] = sid
        block("Harness: Der Vertrag ist aktiv, hat aber keine 'checks'. Ohne einen Check, der rot "
              "werden kann, gibt es keinen Beleg fuer 'fertig'. Schlage dem Nutzer einen Check-Befehl "
              "vor (Tests, Typpruefung, Lint, Build) und lass ihn in CONTRACT.md eintragen.")
    raise SystemExit(0)

if not state.get("dirty", True):
    # Nichts geschrieben seit dem letzten Lauf: bewusste Pause (Rueckfrage, Zwischenstand).
    # Kein Block, keine Zaehler, kein Eintrag unter 'Blockiert'.
    if state.get("last_red"):
        emit({"systemMessage": "Harness: Pause - Checks waren beim letzten Lauf rot, seitdem keine Aenderung."})
    raise SystemExit(0)

max_blocks = int(cfg.get("gate_versuche_max", 5))
max_same = int(cfg.get("gleicher_fehler_max", 2))
if state.get("gate_blocks", 0) >= max_blocks:
    escalate("Budget erschoepft (%d Reparaturversuche in Folge)" % max_blocks,
             "Letzter Fehler siehe Verlauf.")

timeout = int(cfg.get("check_timeout_sek", 600))
LOG = HARNESS / "check.log"


def run_check(cmd):
    """Ausgabe in eine Datei statt in Pipes: Startet der Check einen Hintergrundprozess
    (z. B. Gradle-Daemon), erbt der die Handles - bei Pipes kaeme nie EOF und der Hook
    haenge bis zum Timeout oder ewig. Mit Datei wartet nur wait() auf den Check selbst."""
    with open(LOG, "wb") as f:
        posix = os.name != "nt"
        p = subprocess.Popen(cmd, shell=True, cwd=str(ROOT), stdin=subprocess.DEVNULL,
                             stdout=f, stderr=subprocess.STDOUT, start_new_session=posix)
        try:
            code = p.wait(timeout=timeout)
        except subprocess.TimeoutExpired:
            if posix:
                try:
                    os.killpg(p.pid, signal.SIGKILL)
                except Exception:
                    p.kill()
            else:
                subprocess.run(["taskkill", "/T", "/F", "/PID", str(p.pid)],
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            try:
                p.wait(timeout=10)
            except Exception:
                pass
            code = None
    out = LOG.read_bytes()[-20000:].decode("utf-8", "replace")
    if code is None:
        return out + "\nTimeout nach %d s (check_timeout_sek)" % timeout, -1
    return out, code


failed = []
for cmd in checks:
    try:
        out, code = run_check(cmd)
    except Exception as e:  # Befehl nicht startbar
        out, code = "Konnte nicht gestartet werden: %s" % e, -2
    if code != 0:
        tail = "\n".join(out.strip().splitlines()[-40:])[-2500:]
        failed.append((cmd, code, tail))

if not failed:
    state.update(dirty=False, last_red=False, same_count=0, last_sig=None, gate_blocks=0,
                 last_green=now_str())
    start = state.get("session_start", 0)
    try:
        stale = PROGRESS_FILE.exists() and PROGRESS_FILE.stat().st_mtime < start
    except Exception:
        stale = False
    if stale and state.get("progress_reminded") != sid:
        state["progress_reminded"] = sid
        block("Harness: Checks gruen (%d/%d). .harness/PROGRESS.md wurde in dieser Sitzung noch nicht "
              "aktualisiert. Trage Erledigt/Entscheidungen/Sackgassen ein (und committe, falls git), "
              "dann beenden." % (len(checks), len(checks)))
    save_state(state)
    emit({"systemMessage": "Harness: Checks gruen (%d/%d)." % (len(checks), len(checks))})
    raise SystemExit(0)

# Rot. Zwischen zwei Laeufen wurde geschrieben (sonst kaeme man hier nicht hin),
# also war es ein echter Reparaturversuch und zaehlt fuer 'gleicher Fehler'.
state["dirty"] = False
state["last_red"] = True
sig = signature("".join(c + t for c, _, t in failed))
state["same_count"] = state.get("same_count", 0) + 1 if sig == state.get("last_sig") else 1
state["last_sig"] = sig
first = failed[0]
first_line = next((l for l in reversed(first[2].splitlines()) if l.strip()), "")[:200]

if state["same_count"] >= max_same:
    escalate("derselbe Fehler %dx in Folge" % state["same_count"],
             "Check `%s` (Exit %s): %s" % (first[0], first[1], first_line))

state["gate_blocks"] = state.get("gate_blocks", 0) + 1
parts = ["Harness-Gate: %d von %d Checks rot - 'fertig' ist nicht belegt." % (len(failed), len(checks))]
for cmd, code, tail in failed:
    parts.append("\n$ %s   (Exit %s)\n%s" % (cmd, code, tail))
parts.append("\nRepariere die Ursache (Test nicht aufweichen, Check nicht umgehen). Versuch %d von %d. "
             "Tritt nach einer Reparatur derselbe Fehler noch einmal auf, stoppt die Harness und eskaliert "
             "an den Nutzer. Ist das hier eine bewusste Pause (Rueckfrage an den Nutzer, Zwischenstand "
             "einer laengeren Aufgabe), sag das in einem Satz und beende ohne weitere Aenderung - "
             "dann laesst die Harness die Pause zu." % (state["gate_blocks"], max_blocks))
block("\n".join(parts))
