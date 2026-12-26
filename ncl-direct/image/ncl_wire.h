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
