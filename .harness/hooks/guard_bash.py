"""PreToolUse (Bash|PowerShell): verbotene Befehle sperren, irreversible erfragen.

Muster stehen in .harness/config.json unter befehle.verboten / befehle.irreversibel
(regulaere Ausdruecke, Gross-/Kleinschreibung egal). Gilt fuer den ganzen
Befehl, also auch fuer 'cd x && git push'.
"""
import re

from common import (CHECKPOINT_CMD, HALT_MSG, READONLY_CMD, load_config, load_state, parse_contract,
                    pending_halt, pre_tool_decision, read_input, shell_only)

inp = read_input()
cmd = (inp.get("tool_input") or {}).get("command") or ""
if not cmd.strip():
    raise SystemExit(0)

cfg = load_config()
befehle = cfg.get("befehle") or {}


def first_hit(patterns):
    for p in patterns or []:
        try:
            if re.search(p, cmd, re.I):
                return p
        except re.error:
            continue
    return None


hit = first_hit(befehle.get("verboten"))
if hit:
    pre_tool_decision("deny", "Harness-Wand: Befehl ist gesperrt (Muster '%s'). Nicht umformulieren, "
                              "um die Sperre zu umgehen - den Nutzer fragen." % hit,
                      inp.get("tool_name", ""), cmd)

if not shell_only(cmd, READONLY_CMD, CHECKPOINT_CMD):
    contract = parse_contract()
    halt = pending_halt(contract, load_state())
    if halt is not None:
        pre_tool_decision("deny", HALT_MSG % halt, inp.get("tool_name", ""), cmd)

hit = first_hit(befehle.get("irreversibel"))
if hit:
    pre_tool_decision("ask", "Harness: irreversible Aktion (Muster '%s') - ein Mensch gibt frei." % hit,
                      inp.get("tool_name", ""), cmd)
