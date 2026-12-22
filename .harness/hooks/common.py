"""Gemeinsame Helfer fuer die Harness-Hooks (nur Standardbibliothek).

Die Hooks liegen immer unter <projekt>/.harness/hooks/ - daraus ergibt sich
das Projektverzeichnis, unabhaengig davon, in welchem Unterordner Claude
gerade arbeitet.
"""
import hashlib
import json
import os
import re
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
HARNESS = ROOT / ".harness"
STATE_FILE = HARNESS / "state.json"
CONFIG_FILE = HARNESS / "config.json"
CONTRACT_FILE = HARNESS / "CONTRACT.md"
PROGRESS_FILE = HARNESS / "PROGRESS.md"

DEFAULT_CONFIG = {
    "checks": [],
    "check_timeout_sek": 600,
    "geschuetzt": [],
    "befehle": {"verboten": [], "irreversibel": []},
    "gleicher_fehler_max": 2,
    "gate_versuche_max": 5,
    "trace": True,
}

# Dateien, die der Harness selbst gehoeren: Aenderung nur mit Rueckfrage.
INFRA = [
    ".harness/hooks/**",
    ".harness/config.json",
    ".claude/settings.json",
    ".claude/settings.local.json",
]
# Immer beschreibbar, auch ausserhalb des Vertrags-Scopes.
ALWAYS_WRITABLE = [".harness/PROGRESS.md", ".harness/FEHLERLOG.md"]
# Im Entwurf (Planungsphase) nur diese Dateien beschreibbar.
DRAFT_WRITABLE = ALWAYS_WRITABLE + [".harness/CONTRACT.md"]


# ---------------------------------------------------------------- Ein-/Ausgabe
def read_input():
    try:
        raw = sys.stdin.buffer.read()
        return json.loads(raw.decode("utf-8") or "{}")
    except Exception:
        return {}


def emit(obj):
    sys.stdout.write(json.dumps(obj, ensure_ascii=True))
    sys.stdout.flush()


def trace(entry):
    """Haengt eine Zeile an .harness/trace.jsonl an (falls trace aktiv)."""
    try:
        if not load_config().get("trace", True):
            return
        f = HARNESS / "trace.jsonl"
        if f.exists() and f.stat().st_size > 5_000_000:
            f.replace(HARNESS / "trace.old.jsonl")
        entry = dict({"t": time.strftime("%Y-%m-%dT%H:%M:%S")}, **entry)
        with open(f, "a", encoding="utf-8") as fh:
            fh.write(json.dumps(entry, ensure_ascii=False) + "\n")
    except Exception:
        pass


def pre_tool_decision(kind, reason, tool="", target=""):
    """kind: allow | deny | ask"""
    trace({"tool": tool, "ziel": str(target)[:300], "harness": kind, "grund": reason[:200]})
    emit({
        "hookSpecificOutput": {
            "hookEventName": "PreToolUse",
            "permissionDecision": kind,
            "permissionDecisionReason": reason,
        }
    })
    sys.exit(0)


# ---------------------------------------------------------------- Konfiguration
def load_config():
    cfg = json.loads(json.dumps(DEFAULT_CONFIG))
    try:
        user = json.loads(CONFIG_FILE.read_text(encoding="utf-8"))
        for k, v in user.items():
            if k.startswith("_"):
                continue
            if isinstance(v, dict) and isinstance(cfg.get(k), dict):
                cfg[k].update(v)
            else:
                cfg[k] = v
    except Exception:
        pass
    return cfg


def load_state():
    try:
        return json.loads(STATE_FILE.read_text(encoding="utf-8"))
    except Exception:
        return {}


def save_state(state):
    try:
        tmp = STATE_FILE.with_suffix(".tmp%d" % os.getpid())
        tmp.write_text(json.dumps(state, indent=1), encoding="utf-8")
        os.replace(tmp, STATE_FILE)
    except Exception:
        pass


# ---------------------------------------------------------------- Vertrag
def _unquote(v):
    v = v.strip()
    # Nur echte Klammer-Anfuehrungszeichen entfernen: '"a" -c "b"' ist ein Befehl, kein Zitat.
    if len(v) >= 2 and v[0] == v[-1] and v[0] in "\"'" and v[0] not in v[1:-1]:
        return v[1:-1]
    return v


def parse_contract(text=None):
    """Liest den ```harness-Block aus CONTRACT.md (key: wert / key: + '- item')."""
    if text is None:
        try:
            text = CONTRACT_FILE.read_text(encoding="utf-8")
        except Exception:
            return {}
    m = re.search(r"```harness[^\n]*\n(.*?)```", text, re.S)
    if not m:
        return {}
    data, key = {}, None
    for line in m.group(1).splitlines():
        s = line.strip()
        if not s or s.startswith("#"):
            continue
        item = re.match(r"^\s*-\s+(.*)$", line)
        if item and key:
            if not isinstance(data.get(key), list):
                data[key] = []
            val = _unquote(item.group(1))
            if val:
                data[key].append(val)
            continue
        kv = re.match(r"^([A-Za-z_]+)\s*:\s*(.*)$", line)
        if kv:
            key = kv.group(1).lower()
            val = kv.group(2).strip()
            data[key] = _unquote(val) if val else []
    return data


def contract_status(c):
    return str(c.get("status", "")).strip().lower()


def contract_active(c):
    return contract_status(c) in ("aktiv", "active")


def contract_draft(c):
    return contract_status(c) in ("entwurf", "draft")


# Shell-Befehle, die nur lesen (zaehlen nicht als Aenderung, am Haltepunkt erlaubt).
READONLY_CMD = re.compile(r"^\s*(cd|ls|dir|cat|type|head|tail|less|grep|rg|find|pwd|echo|which|where|wc|"
                          r"Get-ChildItem|Get-Content|Select-String|Set-Location|"
                          r"git\s+(status|log|diff|show|branch|remote|rev-parse|blame))\b", re.I)
# Am Haltepunkt zusaetzlich erlaubt: lokaler Checkpoint (kein push).
CHECKPOINT_CMD = re.compile(r"^\s*git\s+(add|commit)\b", re.I)


def shell_only(cmd, *patterns):
    """True, wenn jeder Teil einer Befehlskette (&&, ||, ;, |) zu einem der Muster passt
    und keine Ausgabe-Umleitung in Dateien vorkommt."""
    c = re.sub(r"\d?>\s*(&\d|/dev/null|\$null|NUL)\b", "", str(cmd))
    if ">" in c:
        return False
    parts = [p for p in re.split(r"&&|\|\||;|\|", c) if p.strip()]
    return bool(parts) and all(any(p_.match(part) for p_ in patterns) for part in parts)

HALT_MSG = ("Harness-Haltepunkt: Einheit %d ist abgehakt - jetzt nicht weiterarbeiten (keine Aenderungen, "
            "Checks, Agenten oder Skills; erlaubt sind nur lesende Befehle und git add/commit). Dem Nutzer kurz berichten (was erledigt ist, Beleg, naechste "
            "Einheit) und den Zug beenden. Weiter erst, wenn er mit 'weiter' (oder ja/ok/passt/los) antwortet.")


# ---------------------------------------------------------------- Plan / Haltepunkte
GO_WORDS = re.compile(r"^\W*(ja|jo|jep|ok|okay|passt|weiter\w*|mach\s+weiter|los|go|gut|top|"
                      r"freigabe|freigegeben|einverstanden|yes)\b", re.I)

# Nachrichten, die nicht vom Nutzer stammen, geben nie frei - egal was darin steht
NOT_USER = ("<cross-session-message", "<agent-message", "<task-notification", "<side-sessions-event",
            "<ci-monitor-event", "[SYSTEM NOTIFICATION")
# Hinweisbloecke, die die App VOR die Nutzernachricht setzt (z. B. "Linked sessions now ...")
LEADING_REMINDERS = re.compile(r"\A(?:\s*<system-reminder>.*?</system-reminder>)+", re.S)


def user_text(prompt):
    """Der vom Nutzer getippte Teil: fuehrende <system-reminder>-Bloecke der App entfernt."""
    return LEADING_REMINDERS.sub("", str(prompt)).strip()


def is_release(prompt):
    """Gibt diese Nachricht einen Haltepunkt frei? Nur, wenn der Nutzertext mit einem Freigabewort beginnt."""
    p = str(prompt)
    if any(marker in p for marker in NOT_USER):
        return False
    rest = user_text(p)
    # Bleibt eine Hinweis-Markierung uebrig (z. B. ein Sitzungsname, der den Block vorzeitig schliesst),
    # ist unklar, was der Nutzer getippt hat: nicht freigeben
    if "system-reminder>" in rest:
        return False
    return bool(GO_WORDS.match(rest))


def plan_units():
    """[(nummer, erledigt)] aus '## Plan' in PROGRESS.md (Nummer aus '1.' oder Position)."""
    return [(num, done) for num, done, _ in plan_units_sig()]


def plan_units_sig():
    """[(nummer, erledigt, kennung)]; kennung = Signatur des Zeilentexts ohne Haekchen."""
    try:
        text = PROGRESS_FILE.read_text(encoding="utf-8")
    except Exception:
        return []
    m = re.search(r"^##\s*Plan\s*$(.*?)(?=^##\s|\Z)", text, re.S | re.M)
    if not m:
        return []
    body = m.group(1)
    # Mehrere Vertraege untereinander ("### Vertrag 5 ...", "### Vertrag 4 ..."): nur der erste
    # Abschnitt ist der laufende Plan. Sonst gelten alte abgehakte Einheiten als Haltepunkt
    # (Fehlalarm im Projekt T4-Diagnose-App, 2026-11-26).
    subs = re.split(r"^###\s.*$", body, flags=re.M)
    if len(subs) > 1:
        body = subs[1]
    units = []
    for line in body.splitlines():
        it = re.match(r"^\s*[-*]\s*\[([ xX])\]\s*(?:(\d+)[.)])?", line)
        if it:
            num = int(it.group(2)) if it.group(2) else len(units) + 1
            text_only = re.sub(r"\[[ xX]\]", "", line, count=1).strip()
            # Nummer mit in die Kennung: signature() ersetzt Ziffern, sonst gelten "1. Einheit" und
            # "2. Einheit" als dieselbe Zeile und der zweite Haltepunkt wuerde uebersprungen
            units.append((num, it.group(1).lower() == "x", "%d:%s" % (num, signature(text_only))))
    return units


def halt_after(contract):
    """None = keine Haltepunkte, 'alle' = jede Einheit, sonst Menge von Einheitsnummern."""
    v = contract.get("haltepunkte")
    vals = v if isinstance(v, list) else re.split(r"[,\s]+", str(v or ""))
    vals = [str(x).strip().lower() for x in vals if str(x).strip()]
    if not vals or vals[0] in ("keine", "nein", "none", "aus"):
        return None
    if vals[0] in ("jede_einheit", "jede", "alle", "immer", "each"):
        return "alle"
    nums = {int(x) for x in vals if x.isdigit()}
    return nums or None


def contract_key(contract):
    return signature(str(contract.get("ziel", "")) + "|" + "|".join(as_list(contract.get("scope"))))


def pending_halt(contract, state):
    """Nummer der erledigten Einheit, nach der auf den Nutzer gewartet wird, sonst None."""
    if not contract_active(contract):
        return None
    halts = halt_after(contract)
    if halts is None:
        return None
    acked = state.get("halt_acked") or {}
    # Gesehen wird je Plan-Zeile (Text-Signatur) gespeichert, nicht je Nummer: Eine "3." aus einem
    # alten Plan darf den Haltepunkt der neuen "3." nicht vorab freigeben (Fehlalarm 2026-11-26).
    done_ok = set(acked.get("sigs", [])) if acked.get("key") == contract_key(contract) else set()
    for num, done, sig in plan_units_sig():
        if done and sig not in done_ok and (halts == "alle" or num in halts):
            return num
    return None


def ack_halts(contract, state):
    """Alle bisher erledigten Einheiten als vom Nutzer gesehen markieren."""
    units = plan_units_sig()
    state["halt_acked"] = {"key": contract_key(contract),
                           "units": sorted(n for n, done, _ in units if done),
                           "sigs": sorted(s for _, done, s in units if done)}


def text_after_edit(current, tool, ti):
    """Dateiinhalt nach Write/Edit/MultiEdit (fuer die Freigabe-Pruefung)."""
    if tool == "Write":
        return str(ti.get("content") or "")
    edits = ti.get("edits") if tool == "MultiEdit" else [ti]
    text = current
    for e in edits or []:
        old, new = str(e.get("old_string") or ""), str(e.get("new_string") or "")
        if old:
            text = text.replace(old, new) if e.get("replace_all") else text.replace(old, new, 1)
    return text


def as_list(v):
    if isinstance(v, list):
        return v
    if isinstance(v, str) and v.strip():
        return [v.strip()]
    return []


# ---------------------------------------------------------------- Pfade / Globs
def rel_path(file_path):
    """Pfad relativ zum Projekt mit '/'; None wenn ausserhalb des Projekts."""
    if not file_path:
        return None
    p = Path(file_path)
    if not p.is_absolute():
        p = ROOT / p
    try:
        a = os.path.normcase(os.path.abspath(str(p)))
        r = os.path.normcase(os.path.abspath(str(ROOT)))
    except Exception:
        return None
    if a == r:
        return ""
    if not a.startswith(r.rstrip(os.sep) + os.sep):
        return None
    return a[len(r.rstrip(os.sep)) + 1:].replace("\\", "/")


def _glob_re(g):
    out, i = "", 0
    while i < len(g):
        if g.startswith("**/", i):
            out += "(?:.*/)?"
            i += 3
            continue
        if g.startswith("**", i):
            out += ".*"
            i += 2
            continue
        c = g[i]
        out += "[^/]*" if c == "*" else "[^/]" if c == "?" else re.escape(c)
        i += 1
    return re.compile("^" + out + "$", re.I if os.name == "nt" else 0)


def matches(rel, pattern):
    g = pattern.replace("\\", "/").strip()
    if g.startswith("./"):
        g = g[2:]
    if not g:
        return False
    if g.endswith("/"):
        g += "**"
    if _glob_re(g).match(rel):
        return True
    # Ohne Wildcard: Verzeichnisname deckt alles darunter ab.
    if not any(ch in g for ch in "*?["):
        a, b = (rel.lower(), g.lower()) if os.name == "nt" else (rel, g)
        return a == b or a.startswith(b.rstrip("/") + "/")
    return False


def matches_any(rel, patterns):
    return next((p for p in patterns if matches(rel, p)), None)


# ---------------------------------------------------------------- Sonstiges
def now_str():
    return time.strftime("%Y-%m-%d %H:%M")


def signature(text):
    t = text.lower()
    t = re.sub(r"0x[0-9a-f]+", "#", t)
    t = re.sub(r"\d+(\.\d+)?", "#", t)
    t = re.sub(r"\s+", " ", t)
    return hashlib.sha1(t.encode("utf-8", "replace")).hexdigest()[:16]


def append_blocked(entry):
    """Traegt einen Eintrag unter '## Blockiert' in PROGRESS.md ein."""
    try:
        text = PROGRESS_FILE.read_text(encoding="utf-8") if PROGRESS_FILE.exists() else "# PROGRESS\n"
        lines = text.splitlines()
        idx = next((i for i, l in enumerate(lines) if l.strip().lower().startswith("## blockiert")), None)
        if idx is None:
            lines += ["", "## Blockiert", entry]
        else:
            lines.insert(idx + 1, entry)
        PROGRESS_FILE.write_text("\n".join(lines) + "\n", encoding="utf-8")
    except Exception:
        pass
