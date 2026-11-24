"""PreToolUse (Edit|Write|MultiEdit|NotebookEdit): Waende fuer Dateizugriffe.

Reihenfolge:
  1. Harness-Infrastruktur (Hooks, config, settings) -> Rueckfrage beim Nutzer
  2. CONTRACT.md:
       - bei aktivem Vertrag                          -> Rueckfrage (Agent erweitert sich
                                                          nicht selbst den Scope)
       - Aenderung, die den Vertrag aktiviert         -> Rueckfrage = Freigabe von Vertrag
                                                          und Plan durch den Nutzer
  3. Vertrag im Entwurf (Planungsphase)              -> nur CONTRACT/PROGRESS/FEHLERLOG,
                                                          alles andere verweigert
  4. PROGRESS.md / FEHLERLOG.md                        -> immer erlaubt
  5. offener Haltepunkt (Einheit abgehakt, Nutzer
     hat noch nicht 'weiter' gesagt)                   -> verweigert
  6. geschuetzt (config) + nie (Vertrag)               -> verweigert
  7. aktiver Vertrag mit scope, Datei nicht im scope   -> verweigert
Dateien ausserhalb des Projekts (Scratchpad, Memory) werden nicht angefasst.
"""
from common import (ALWAYS_WRITABLE, CONTRACT_FILE, DRAFT_WRITABLE, HALT_MSG, INFRA, as_list,
                    contract_active, contract_draft, load_config, load_state, matches, matches_any,
                    parse_contract, pending_halt, pre_tool_decision, read_input, rel_path,
                    text_after_edit)

inp = read_input()
TOOL = str(inp.get("tool_name") or "")
ti = inp.get("tool_input") or {}
rel = rel_path(ti.get("file_path") or ti.get("notebook_path") or ti.get("path"))
if rel is None or rel == "":
    raise SystemExit(0)

cfg = load_config()
contract = parse_contract()
active = contract_active(contract)


def decide(kind, reason):
    pre_tool_decision(kind, reason, TOOL, rel)


hit = matches_any(rel, INFRA)
if hit:
    decide("ask", "Harness-Wand: '%s' gehoert zur Harness-Infrastruktur (%s). "
                  "Nur mit ausdruecklicher Zustimmung des Nutzers aendern." % (rel, hit))

if matches(rel, ".harness/CONTRACT.md"):
    if active:
        decide("ask", "Harness-Wand: Der Vertrag ist aktiv. Aenderungen an Ziel, Scope oder Checks "
                      "muss der Nutzer freigeben.")
    try:
        current = CONTRACT_FILE.read_text(encoding="utf-8")
    except Exception:
        current = ""
    if contract_active(parse_contract(text_after_edit(current, TOOL, ti))):
        decide("ask", "Harness-Freigabe: Diese Aenderung aktiviert Vertrag und Plan - ab dann wird "
                      "umgesetzt. Nur bestaetigen, wenn du Ziel, Scope, fertig_wenn, Checks und den "
                      "Plan in .harness/PROGRESS.md geprueft hast.")
    raise SystemExit(0)

if contract_draft(contract) and not matches_any(rel, DRAFT_WRITABLE):
    decide("deny", "Harness-Wand: Vertrag und Plan sind noch im Entwurf - nicht umsetzen, bevor der "
                   "Nutzer freigegeben hat. Zeig ihm Vertrag und Plan, nimm Korrekturen auf und "
                   "aktiviere erst nach seinem ausdruecklichen OK (status: aktiv).")

if matches_any(rel, ALWAYS_WRITABLE):
    raise SystemExit(0)

halt = pending_halt(contract, load_state()) if active else None
if halt is not None:
    decide("deny", HALT_MSG % halt)

never = as_list(cfg.get("geschuetzt")) + as_list(contract.get("nie"))
hit = matches_any(rel, never)
if hit:
    decide("deny", "Harness-Wand: '%s' ist geschuetzt (Regel '%s'). Nicht ueber Umwege (Shell, "
                   "Kopie) aendern - frag den Nutzer, ob die Regel gelockert werden soll." % (rel, hit))

scope = as_list(contract.get("scope"))
if active and scope and not matches_any(rel, scope):
    decide("deny", "Harness-Wand: '%s' liegt ausserhalb des Vertrags-Scopes (%s). Wenn die Aenderung "
                   "wirklich noetig ist: anhalten, in PROGRESS.md unter 'Blockiert' begruenden und den "
                   "Nutzer fragen, ob der Scope erweitert wird." % (rel, ", ".join(scope)))
