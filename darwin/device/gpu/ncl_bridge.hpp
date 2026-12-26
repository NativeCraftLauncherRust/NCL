// SPDX-License-Identifier: GPL-2.0-or-later
#pragma once

#include <array>
#include <atomic>
#include <bit>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <span>

namespace ncl::bridge {

// One producer, one request in flight. A TRANSFER_TO_HOST_3D fence is the
// doorbell. Never retain a pointer into guest RAM after dispatch returns.
using Sink = bool (*)(std::uint32_t, std::uint32_t) noexcept;
inline std::atomic<Sink> sink {nullptr};
using Scene = std::array<std::uint32_t, 112>;
using MeshSink = bool (*)(std::uint32_t, std::uint32_t, const Scene&) noexcept;
inline std::atomic<MeshSink> meshSink {nullptr};
inline constexpr std::uint32_t meshBytes = 512;

inline bool validScene(const Scene& scene) noexcept
{
    if (scene[0] != (8U | (12U << 16)) || scene[1] != (8U | (8U << 16)))
        return false;
    for (unsigned i = 0; i < 40; ++i) {
        const auto value = std::bit_cast<float>(scene[2 + i]);
        if (!std::isfinite(value) || value > 1.0F || value < (i % 5 < 2 ? -1.0F : 0.0F))
            return false;
    }
    for (unsigned i = 42; i < 48; ++i)
        if ((scene[i] & 65535U) >= 8 || (scene[i] >> 16) >= 8)
            return false;
    return true;
}
using GLFrame = std::array<std::uint32_t, 1008>;
using GLSink = bool (*)(std::uint32_t, const GLFrame&) noexcept;
inline std::atomic<GLSink> glSink {nullptr};

inline bool validFrame(std::span<const std::uint32_t> frame, bool large = false) noexcept
{
    if (frame.size() < 4) return false;
    const bool direct = large && frame[3] != 0;
    const auto end = frame[0];
    if (end < 4 || end > frame.size() || frame[2] > (large ? 1024U : 28U) ||
        (frame[3] && (!direct || !(frame[3] & 65535) || (frame[3] & 65535) > 8192 ||
                      !(frame[3] >> 16) || (frame[3] >> 16) > 8192 || !frame[2])))
        return false;
    unsigned pos = 4;
    for (unsigned i = 0; i < frame[2]; ++i) {
        if (end - pos < 4)
            return false;
        const auto count = frame[pos], flags = frame[pos + 1];
        const auto width = frame[pos + 2], height = frame[pos + 3];
        if (!count || count > (large ? 6144U : 96U) || count % 3 || flags > (direct ? 0xffffffU : 127U) ||
            !height || (width == 0 ? (!direct || height > i) :
                (width > (large ? 2048U : 16U) || height > (large ? 2048U : 16U))))
            return false;
        pos += 4;
        const unsigned floats = count * 10 + ((flags & 256U) ? 32U : 0U);
        if (floats + width * height > end - pos)
            return false;
        for (unsigned j = 0; j < floats; ++j) {
            auto f = std::bit_cast<float>(frame[pos++]);
            if (!std::isfinite(f) || std::abs(f) > 1.0e6F)
                return false;
        }
        pos += width * height;
    }
    return pos == end;
}

inline constexpr std::uint32_t magic = 0x324c434eU; // NCL2 little endian
inline constexpr std::size_t pageBytes = 4096;
inline constexpr std::uint32_t messageBytes = 64;

inline bool consume(void* memory, std::size_t size, Sink receive,
                    std::uint32_t length = messageBytes) noexcept
{
    if (!receive || !memory || size != pageBytes ||
        reinterpret_cast<std::uintptr_t>(memory) % alignof(std::uint32_t) != 0)
        return false;
    auto* words = static_cast<std::uint32_t*>(memory);
    const auto read = [words](unsigned index) {
        return __atomic_load_n(words + index, __ATOMIC_RELAXED);
    };
    const auto sequence = __atomic_load_n(words + 4, __ATOMIC_ACQUIRE);
    if (read(0) != magic || read(1) != 0x4752424dU || sequence == 0 ||
        read(8) != 0)
        return false;
    const auto angle = read(5);
    const bool valid = read(2) == 1 && read(3) == messageBytes &&
        angle < 360000 && read(6) == (sequence ^ angle ^ magic) &&
        read(7) == 1 && read(4) == sequence;
    // 1 queued, 2 malformed, 3 UI busy. ACK does not imply presentation.
    std::uint32_t result = 2;
    if (length == messageBytes && valid) {
        result = receive(sequence, angle) ? 1U : 3U;
    } else if (length == meshBytes && read(2) == 2 && read(3) == meshBytes &&
               read(7) == 2 && angle < 360000) {
        Scene snapshot {};
        auto hash = sequence ^ angle ^ magic;
        for (unsigned i = 0; i < snapshot.size(); ++i) {
            snapshot[i] = read(16 + i);
            hash = (hash ^ snapshot[i]) * 16777619U;
        }
        const auto draw = meshSink.load(std::memory_order_acquire);
        if (hash == read(6) && read(4) == sequence && validScene(snapshot) && draw)
            result = draw(sequence, angle, snapshot) ? 1U : 3U;
    }
    if (length == pageBytes && read(2) == 3 && read(3) == pageBytes && read(7) == 3) {
        GLFrame frame {};
        auto hash = sequence ^ magic;
        for (unsigned i = 0; i < frame.size(); ++i) {
            frame[i] = read(16 + i);
            hash = (hash ^ frame[i]) * 16777619U;
        }
        const auto draw = glSink.load(std::memory_order_acquire);
        if (hash == read(6) && read(4) == sequence && validFrame(frame) && draw)
            result = draw(sequence, frame) ? 1U : 3U;
    }
    __atomic_store_n(words + 9, result, __ATOMIC_RELAXED);
    __atomic_store_n(words + 8, sequence, __ATOMIC_RELEASE);
    return true;
}
} // namespace ncl::bridge
