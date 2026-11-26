// Elección de objetivo rival para efectos de ventana "self"
// (Android DuelActivity.activateSelfWindow: Aqua Spirit 1517, Garuda 1519,
// Invitation to a Dark Sleep 1332). El choice del motor es 1 + zona rival.
// Módulo puro, sin DOM.

export function selfTargetChoice(zone: number): number {
  return 1 + zone;
}
