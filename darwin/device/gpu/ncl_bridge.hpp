// SPDX-License-Identifier: GPL-2.0-or-later
#pragma once

#include <atomic>
#include <cstddef>
#include <cstdint>

namespace ncl::bridge {

// One producer, one request in flight. A TRANSFER_TO_HOST_3D fence is the
// doorbell. Never retain a pointer into guest RAM after dispatch returns.
using Sink = bool (*)(std::uint32_t, std::uint32_t) noexcept;
inline std::atomic<Sink> sink {nullptr};
inline constexpr std::uint32_t magic = 0x324c434eU; // NCL2 little endian
inline constexpr std::size_t pageBytes = 4096;
inline constexpr std::uint32_t messageBytes = 64;

inline bool consume(void* memory, std::size_t size, Sink receive) noexcept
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
    const std::uint32_t result = !valid ? 2U : (receive(sequence, angle) ? 1U : 3U);
    __atomic_store_n(words + 9, result, __ATOMIC_RELAXED);
    __atomic_store_n(words + 8, sequence, __ATOMIC_RELEASE);
    return true;
}
} // namespace ncl::bridge
