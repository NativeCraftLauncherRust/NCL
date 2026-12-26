// SPDX-License-Identifier: GPL-2.0-or-later
#pragma once
#include <stdint.h>

// The Linux ARM64 client and Apple ARM64 host both use little-endian words.
static inline void ncl_submit(uint32_t *page, uint32_t sequence, uint32_t angle)
{
    page[0] = 0x324c434e;
    page[1] = 0x4752424d;
    page[2] = 1;
    page[3] = 64;
    page[5] = angle;
    page[6] = sequence ^ angle ^ page[0];
    page[7] = 1;
    page[8] = 0;
    page[9] = 0;
    __atomic_store_n(page + 4, sequence, __ATOMIC_RELEASE);
}

static inline uint32_t ncl_response(uint32_t *page, uint32_t sequence)
{
    if (!sequence || __atomic_load_n(page + 8, __ATOMIC_ACQUIRE) != sequence)
        return 0;
    return __atomic_load_n(page + 9, __ATOMIC_RELAXED);
}

// V2: 64-byte control header + 448-byte indexed scene. All words little endian.
#include <string.h>
static inline void ncl_scene(uint32_t *data)
{
    data[0] = 8u | (12u << 16);
    data[1] = 8u | (8u << 16);
    // xyz, uv. Draw the near quad first so the overlap tests depth writes.
    const float vertices[8][5] = {
        {-0.80f,  0.65f, .2f, .00f, .00f}, { .30f,  .65f, .2f, .50f, .00f},
        { .30f, -0.35f, .2f, .50f, 1.0f}, {-.80f, -.35f, .2f, .00f, 1.0f},
        {-0.30f,  0.35f, .8f, .50f, .00f}, { .80f,  .35f, .8f, 1.0f, .00f},
        { .80f, -0.65f, .8f, 1.0f, 1.0f}, {-.30f, -.65f, .8f, .50f, 1.0f}
    };
    const uint16_t indices[] = {0,1,2, 0,2,3, 4,5,6, 4,6,7};
    memcpy(data + 2, vertices, sizeof(vertices));
    memcpy(data + 42, indices, sizeof(indices));
    for (unsigned i = 0; i < 64; ++i) {
        unsigned x = i % 8, y = i / 8;
        unsigned odd = (x + y) % 2;
        data[48 + i] = x < 4 ? (odd ? 0xff36cffaU : 0xffc8e52aU)
                             : (odd ? 0xffad4798U : 0xff7539e0U);
    }
}

static inline void ncl_submit_mesh(uint32_t *page, uint32_t sequence, uint32_t angle)
{
    page[0] = 0x324c434e;
    page[1] = 0x4752424d;
    page[2] = 2;
    page[3] = 512;
    page[5] = angle;
    page[7] = 2;
    page[8] = page[9] = 0;
    ncl_scene(page + 16);
    uint32_t hash = sequence ^ angle ^ page[0];
    for (unsigned i = 16; i < 128; ++i)
        hash = (hash ^ page[i]) * 16777619U;
    page[6] = hash;
    __atomic_store_n(page + 4, sequence, __ATOMIC_RELEASE);
}
