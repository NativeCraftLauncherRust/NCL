// SPDX-License-Identifier: GPL-2.0-or-later
#pragma once
#import <Foundation/Foundation.h>
#include "ncl_bridge.hpp"
#include "ncl_stream.hpp"

namespace ncl::bridge {
inline void connectUI() noexcept
{
    statsSink.store(
        +[](std::uint32_t serial, std::span<const std::uint32_t> frame) noexcept -> bool {
            static std::atomic_flag busy = ATOMIC_FLAG_INIT;
            if (busy.test_and_set(std::memory_order_acquire))
                return false;
            @autoreleasepool {
                NSData* payload = [NSData dataWithBytes:frame.data() length:frame.size_bytes()];
                dispatch_async(dispatch_get_main_queue(), ^{
                    [[NSNotificationCenter defaultCenter] postNotificationName:@"NCLPerfV7"
                        object:nil userInfo:@{@"serial": @(serial), @"scene": payload}];
                    busy.clear(std::memory_order_release);
                });
            }
            return true;
        }, std::memory_order_release);
    streamSink.store(
        +[](std::uint32_t serial, std::span<const std::uint32_t> frame) noexcept -> bool {
            static std::atomic_flag busy = ATOMIC_FLAG_INIT;
            if (busy.test_and_set(std::memory_order_acquire))
                return false;
            @autoreleasepool {
                NSData* payload = [NSData dataWithBytes:frame.data() length:frame.size_bytes()];
                dispatch_async(dispatch_get_main_queue(), ^{
                    [[NSNotificationCenter defaultCenter] postNotificationName:@"NCLGameFrameV4"
                        object:nil userInfo:@{@"serial": @(serial), @"scene": payload}];
                    busy.clear(std::memory_order_release);
                });
            }
            return true;
        }, std::memory_order_release);
    glSink.store(
        +[](std::uint32_t serial, const GLFrame& frame) noexcept -> bool {
            static std::atomic_flag busy = ATOMIC_FLAG_INIT;
            if (busy.test_and_set(std::memory_order_acquire))
                return false;
            const GLFrame copy = frame;
            dispatch_async(dispatch_get_main_queue(), ^{
                NSData* payload = [NSData dataWithBytes:copy.data() length:sizeof(GLFrame)];
                [[NSNotificationCenter defaultCenter] postNotificationName:@"NCLTriangleFrameV1"
                    object:nil userInfo:@{@"serial": @(serial), @"angle": @0, @"scene": payload}];
                busy.clear(std::memory_order_release);
            });
            return true;
        }, std::memory_order_release);
    meshSink.store(
        +[](std::uint32_t serial, std::uint32_t angle, const Scene& scene) noexcept -> bool {
            static std::atomic_flag busy = ATOMIC_FLAG_INIT;
            if (busy.test_and_set(std::memory_order_acquire))
                return false;
            const Scene copy = scene;
            dispatch_async(dispatch_get_main_queue(), ^{
                NSData* payload = [NSData dataWithBytes:copy.data() length:sizeof(Scene)];
                [[NSNotificationCenter defaultCenter] postNotificationName:@"NCLTriangleFrameV1"
                    object:nil userInfo:@{@"serial": @(serial), @"angle": @(angle), @"scene": payload}];
                busy.clear(std::memory_order_release);
            });
            return true;
        }, std::memory_order_release);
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
