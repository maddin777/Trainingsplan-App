"""PostToolUse (alle Tools): Aenderungen merken (fuer das Stop-Gate) + Trace.

Trace: .harness/trace.jsonl, eine Zeile pro Tool-Aufruf. Damit laesst sich
nach einem Fehlschlag nachvollziehen, was passiert ist (H6), statt zu raten.
"""
from common import READONLY_CMD, load_state, read_input, rel_path, save_state, shell_only, trace

WRITERS = {"Edit", "Write", "MultiEdit", "NotebookEdit"}
SHELLS = {"Bash", "PowerShell"}

inp = read_input()
tool = str(inp.get("tool_name") or "")
ti = inp.get("tool_input") or {}

if tool in WRITERS or (tool in SHELLS and not shell_only(ti.get("command") or "", READONLY_CMD)):
    state = load_state()
    if not state.get("dirty"):
        state["dirty"] = True
        save_state(state)

target = ti.get("file_path") or ti.get("notebook_path") or ti.get("command") or \
    ti.get("pattern") or ti.get("url") or ti.get("description") or ""
if ti.get("file_path"):
    target = rel_path(target) or target
entry = {"s": str(inp.get("session_id") or "")[:8], "tool": tool, "ziel": str(target)[:300]}
resp = inp.get("tool_response")
if isinstance(resp, dict) and (resp.get("is_error") or resp.get("interrupted")):
    entry["fehler"] = True
trace(entry)
