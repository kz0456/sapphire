# SDL for the window and input, newer than the one in Pylon. This commit of the 3.4 branch has fixes that no release has,
# such as raw mouse input stopping after many key presses on Windows (https://github.com/libsdl-org/SDL/issues/16979).
set(SDL_COMMIT 770258c17db9b7bb96fd910426480548253fa3a1)

include(FetchContent)
FetchContent_Declare(
    SDL
    URL https://github.com/libsdl-org/SDL/archive/${SDL_COMMIT}.tar.gz
    URL_HASH SHA256=d476a8763aa8c8f79d9e7dbd75fc0d80a44ab20b1396b062bb99683225062e50
    DOWNLOAD_EXTRACT_TIMESTAMP FALSE
)

function(add_sdl)
    # SDL has its own memcpy and memset, which link time optimisation removes
    set(CMAKE_INTERPROCEDURAL_OPTIMIZATION_RELEASE OFF)
    set(SDL_REVISION "SDL-3.4-${SDL_COMMIT}" CACHE STRING "" FORCE)
    set(SDL_SHARED ON CACHE BOOL "" FORCE)
    foreach (unused STATIC TEST_LIBRARY TESTS EXAMPLES INSTALL AUDIO CAMERA DIALOG GPU HAPTIC HIDAPI JOYSTICK POWER RENDER SENSOR TRAY
             KMSDRM PIPEWIRE)
        set(SDL_${unused} OFF CACHE BOOL "" FORCE)
    endforeach ()
    FetchContent_MakeAvailable(SDL)
endfunction()
add_sdl()
