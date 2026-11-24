"""PreToolUse (Agent|Task|Skill): am offenen Haltepunkt keine Agenten oder Skills starten.

Datei- und Shell-Zugriffe sperren guard_paths.py / guard_bash.py; dieser Hook schliesst
die Luecke, dass nach dem Abhaken z. B. schon der Pruefer oder /harness-abschluss laeuft.
"""
from common import HALT_MSG, load_state, parse_contract, pending_halt, pre_tool_decision, read_input

inp = read_input()
halt = pending_halt(parse_contract(), load_state())
if halt is not None:
    ti = inp.get("tool_input") or {}
    pre_tool_decision("deny", HALT_MSG % halt, str(inp.get("tool_name") or ""),
                      ti.get("description") or ti.get("skill") or ti.get("subagent_type") or "")
