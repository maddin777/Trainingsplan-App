"""UserPromptSubmit: Haltepunkte freigeben.

Steht ein Haltepunkt offen (Einheit abgehakt, Vertrag mit 'haltepunkte'), gibt eine
Nutzernachricht, die mit ja/ok/passt/weiter/los ... beginnt, die naechste Einheit frei
(Hinweisbloecke der App davor zaehlen nicht, siehe common.is_release; Nachrichten anderer
Sitzungen und Agenten geben nie frei).
Jede andere Nachricht (Frage, Korrektur) laesst den Haltepunkt bestehen - Claude geht
darauf ein und wartet weiter.
"""
from common import (ack_halts, emit, is_release, load_state, parse_contract, pending_halt,
                    read_input, save_state, trace, user_text)

inp = read_input()
contract = parse_contract()
state = load_state()
halt = pending_halt(contract, state)
if halt is None:
    raise SystemExit(0)

prompt = str(inp.get("prompt") or "")
if is_release(prompt):
    ack_halts(contract, state)
    save_state(state)
    msg = ("[Harness] Haltepunkt nach Einheit %d: Der Nutzer hat freigegeben. Enthaelt seine Nachricht "
           "Korrekturen, diese zuerst einarbeiten (Plan/Entscheidungen in PROGRESS.md), dann mit der "
           "naechsten Einheit weitermachen." % halt)
else:
    # Beleg fuer die Fehlersuche: was der Hook wirklich bekommen hat (lokal, .harness/trace.jsonl)
    trace({"hook": "user_prompt", "keine_freigabe": repr(prompt[:60]), "nutzertext": repr(user_text(prompt)[:120])})
    msg = ("[Harness] Haltepunkt nach Einheit %d bleibt bestehen: Die Nachricht ist keine Freigabe. "
           "Auf Frage/Korrektur eingehen (Plan in PROGRESS.md darf angepasst werden), aber nicht mit "
           "der naechsten Einheit beginnen. Weiter erst, wenn der Nutzer mit 'weiter' (oder "
           "ja/ok/passt/los) antwortet." % halt)
emit({"hookSpecificOutput": {"hookEventName": "UserPromptSubmit", "additionalContext": msg}})
