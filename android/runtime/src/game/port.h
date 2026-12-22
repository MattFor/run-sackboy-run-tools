// What this port adds to the runtime: the game data read from inside the APK, and changes to the game's own code.
#pragma once

#include <android/asset_manager.h>

#include <cstdio>

namespace zb::game {

// Call before the game library is loaded.
void install_patches();

// Finds the OBB files among the uncompressed assets. Call before the game starts.
void attach_obbs(AAssetManager* assets);

// Opens an OBB file by its usual path; nullptr for every other path.
FILE* open_obb(const char* path);

}  // namespace zb::game
