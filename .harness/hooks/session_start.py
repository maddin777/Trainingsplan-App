"""SessionStart (startup|resume|clear|compact): Zustand aus Dateien laden.

Eine frische oder kompaktierte Sitzung bekommt Vertrag + PROGRESS.md in den
Kontext - so kann sie allein aus Dateien weitermachen.
"""
import time

from common import (CONTRACT_FILE, PROGRESS_FILE, contract_active, contract_draft, emit, load_state,
                    pending_halt,
                    parse_contract, read_input, save_state)

inp = read_input()
state = load_state()
state["session_start"] = time.time()
state["session_id"] = str(inp.get("session_id") or "")
save_state(state)


def read(p, limit):
    try:
        t = p.read_text(encoding="utf-8").strip()
    except Exception:
        return ""
    return t if len(t) <= limit else t[:limit] + "\n[... gekuerzt, ganze Datei lesen: %s]" % p.name


parts = ["[Harness aktiv] Arbeitsregeln: Abschnitt 'Harness' in CLAUDE.md."]
contract = parse_contract()
if contract_active(contract):
    parts.append("AKTIVER VERTRAG (.harness/CONTRACT.md) - nur innerhalb 'scope' arbeiten, dem Plan "
                 "in PROGRESS.md folgen, 'fertig' erst wenn die Checks gruen sind:\n"
                 + read(CONTRACT_FILE, 3000))
elif contract_draft(contract):
    parts.append("VERTRAG IM ENTWURF - Planungsphase. Nicht umsetzen: Vertrag und Plan dem Nutzer "
                 "zeigen, Korrekturen einarbeiten, erst nach seinem ausdruecklichen OK aktivieren "
                 "(Skill /harness-vertrag).\n" + read(CONTRACT_FILE, 3000))
else:
    parts.append("Kein aktiver Vertrag. Fuer Aufgaben ab ca. 20 Minuten oder mit Schreibzugriff "
                 "auf Wichtiges zuerst /harness-vertrag.")
halt = pending_halt(contract, state)
if halt is not None:
    parts.append("OFFENER HALTEPUNKT nach Einheit %d: nicht weiterarbeiten, bis der Nutzer mit "
                 "'weiter' (oder ja/ok/passt/los) freigibt." % halt)
progress = read(PROGRESS_FILE, 4000)
if progress:
    parts.append("STAND (.harness/PROGRESS.md):\n" + progress)

emit({"hookSpecificOutput": {"hookEventName": "SessionStart",
                             "additionalContext": "\n\n".join(parts)}})
