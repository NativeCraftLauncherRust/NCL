// SPDX-License-Identifier: GPL-2.0-or-later
#pragma once
#import <Foundation/Foundation.h>
#include "ncl_bridge.hpp"

namespace ncl::bridge {
inline void connectUI() noexcept
{
    ncl::bridge::sink.store(
        +[](std::uint32_t serial, std::uint32_t millidegrees) noexcept -> bool {
            // Bound UI work even if the guest submits faster than Metal.
            static std::atomic_flag busy = ATOMIC_FLAG_INIT;
            if (busy.test_and_set(std::memory_order_acquire))
                return false;
            dispatch_async(dispatch_get_main_queue(), ^{
                [[NSNotificationCenter defaultCenter]
                    postNotificationName:@"NCLTriangleFrameV1"
                    object:nil
                    userInfo:@{@"serial": @(serial), @"angle": @(millidegrees)}];
                busy.clear(std::memory_order_release);
            });
            return true;
        },
        std::memory_order_release);
}
} // namespace ncl::bridge
