// SPDX-License-Identifier: GPL-2.0-or-later
#pragma once
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
// C ABI for the NCL compatibility context. Use platform GL headers for GL declarations.
int nclGLSubmit(uint32_t* page, uint32_t serial);
int nclGLDemo(uint32_t* page, uint32_t serial, float rotation);
void nclGLReset(void);
int nclGLBeginStream(uint32_t *mapping, size_t bytes);
size_t nclGLEndStream(uint32_t serial);
#ifdef __cplusplus
}
#endif
