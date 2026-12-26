// SPDX-License-Identifier: GPL-2.0-or-later
#pragma once
#if defined(__APPLE__)
#define GL_SILENCE_DEPRECATION
#include <OpenGL/gl.h>
#elif defined(_WIN32)

#define GL_GLEXT_PROTOTYPES
#include <windows.h>
#undef WINGDIAPI
#define WINGDIAPI
#include <GL/gl.h>
#include <GL/glext.h>
#else
#define GL_GLEXT_PROTOTYPES
#include <GL/gl.h>
#endif
#include "ncl_gl.h"
