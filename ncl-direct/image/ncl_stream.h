// SPDX-License-Identifier: GPL-2.0-or-later
#pragma once
#include <stdint.h>
#include <stddef.h>
#include <string.h>
#define NCL_STREAM_MAX (2048u * 2048u * 4u + 4096u)
#define NCL_PIXELS_OFFSET 336u

static inline size_t ncl_seal(uint32_t* p, uint32_t serial) {
    if (!serial || p[16] > (NCL_STREAM_MAX - 64) / 4)
        return 0;
    p[0] = 0x324c434e;
    p[1] = 0x4752424d;
    p[2] = 4;
    p[3] = 64 + 4 * p[16];
    p[5] = 0;
    p[7] = 4;
    p[8] = p[9] = 0;
    uint32_t hash = serial ^ p[0];
    for (unsigned i = 16; i < 16 + p[16]; ++i)
        hash = (hash ^ p[i]) * 16777619U;
    p[6] = hash;
    __atomic_store_n(p + 4, serial, __ATOMIC_RELEASE);
    return p[3];
}

// Reserve a draw directly in mapped GEM memory. glReadPixels writes the tail.
static inline int ncl_blit(uint32_t* p, size_t bytes, unsigned w, unsigned h) {
    if (!p || !w || !h || w > 2048 || h > 2048 || bytes < NCL_PIXELS_OFFSET + w * h * 4)
        return 0;
    uint32_t* data = p + 16;
    data[0] = 68 + w * h;
    data[1] = 0xff000000u;
    data[2] = 1;
    data[3] = 0;
    data[4] = 6;
    data[5] = 8;
    data[6] = w;
    data[7] = h;
    const float vertices[6][10] = {{-1, -1, 0, 1, 0, 0, 1, 1, 1, 1},
        {1, -1, 0, 1, 1, 0, 1, 1, 1, 1}, {1, 1, 0, 1, 1, 1, 1, 1, 1, 1},
        {-1, -1, 0, 1, 0, 0, 1, 1, 1, 1}, {1, 1, 0, 1, 1, 1, 1, 1, 1, 1},
        {-1, 1, 0, 1, 0, 1, 1, 1, 1, 1}};
    memcpy(data + 8, vertices, sizeof vertices);
    return 1;
}
