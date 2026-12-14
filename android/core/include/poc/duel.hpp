#pragma once

namespace poc::duel {

// Engine identity string surfaced through JNI (scaffold-level; real engine
// features land with S4).
const char *engine_version();

// Starting life points in Yu-Gi-Oh! (Power of Chaos ruleset, S4).
int starting_life_points();

}  // namespace poc::duel
