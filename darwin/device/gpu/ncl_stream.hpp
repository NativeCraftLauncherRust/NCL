// SPDX-License-Identifier: GPL-2.0-or-later
#pragma once
#include "ncl_bridge.hpp"
#include <algorithm>
#include <cstring>
#include <new>
#include <vector>

namespace ncl::bridge {
inline constexpr std::uint32_t maxStream = 2048U * 2048U * 4U + 4096U;
using StreamSink = bool (*)(std::uint32_t, std::span<const std::uint32_t>) noexcept;
inline std::atomic<StreamSink> streamSink{nullptr}, statsSink{nullptr};

// A single fenced transfer, even when the guest allocation is fragmented.
// Copy only the declared bytes. Never follow guest offsets or retain guest memory.
template <class Ranges> bool consumeStream(const Ranges& parts, std::uint32_t bytes) noexcept {
    if (bytes < 80 || bytes > maxStream || bytes % 4 || parts.empty() ||
        !parts.front().iov_base || parts.front().iov_len < 64 ||
        reinterpret_cast<std::uintptr_t>(parts.front().iov_base) % 4)
        return false;
    auto* header = static_cast<std::uint32_t*>(parts.front().iov_base);
    const bool stats = header[7] == 7 && bytes == 116;
    const auto receive = (stats ? statsSink : streamSink).load(std::memory_order_acquire);
    if (!receive) return false;
    const auto serial = __atomic_load_n(header + 4, __ATOMIC_ACQUIRE);
    if (!serial || header[0] != magic || header[1] != 0x4752424dU || header[2] != 4 ||
        header[3] != bytes || (!stats && header[7] != 4) || header[8] != 0)
        return false;
    const auto ack = [header, serial](unsigned result) {
        __atomic_store_n(header + 9, result, __ATOMIC_RELAXED);
        __atomic_store_n(header + 8, serial, __ATOMIC_RELEASE);
        return true;
    };
    std::vector<std::uint32_t> frame;
    try {
        frame.resize((bytes - 64) / 4);
    } catch (const std::bad_alloc&) {
        return ack(3);
    }
    std::size_t left = bytes - 64, skip = 64;
    auto* dst = reinterpret_cast<unsigned char*>(frame.data());
    for (const auto& part : parts) {
        if (!part.iov_base || part.iov_len < skip)
            return ack(2);
        const auto n = std::min(left, part.iov_len - skip);
        std::memcpy(dst, static_cast<const unsigned char*>(part.iov_base) + skip, n);
        dst += n;
        left -= n;
        if (!left)
            break;
        skip = 0;
    }
    if (left || frame[0] != frame.size() || (!stats && !validFrame(frame, true)))
        return ack(2);
    auto hash = serial ^ magic;
    for (auto word : frame)
        hash = (hash ^ word) * 16777619U;
    if (hash != header[6] || __atomic_load_n(header + 4, __ATOMIC_ACQUIRE) != serial)
        return ack(2);
    return ack(receive(serial, frame) ? 1 : 3);
}
} // namespace ncl::bridge
