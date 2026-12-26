// SPDX-License-Identifier: GPL-2.0-or-later
#include "../darwin/device/gpu/ncl_bridge.hpp"
#include <cassert>
#include <cstdio>

using namespace ncl::bridge;
static bool accept(std::uint32_t id, const GLFrame& frame) noexcept {
    return id == 1 && frame[2] == 3;
}
int main(int argc, char** argv) {
    assert(argc == 3);
    std::array<std::uint32_t, 1024> page{};
    auto* input = std::fopen(argv[1], "rb");
    assert(input && std::fread(page.data(), 1, pageBytes, input) == pageBytes);
    std::fclose(input);
    glSink.store(accept);
    auto noop = [](std::uint32_t, std::uint32_t) noexcept { return false; };
    assert(consume(page.data(), pageBytes, noop, pageBytes));
    assert(page[8] == 1 && page[9] == 1);
    GLFrame frame{};
    for (unsigned i = 0; i < frame.size(); ++i)
        frame[i] = page[16 + i];
    auto* out = std::fopen(argv[2], "wb");
    assert(out && std::fwrite(frame.data(), 1, sizeof(frame), out) == sizeof(frame));
    std::fclose(out);
    page[8] = 0;
    page[66] ^= 1;
    assert(consume(page.data(), pageBytes, noop, pageBytes) && page[9] == 2);
    for (int field : {0, 2, 4, 5, 6, 7, 8}) {
        auto bad = frame;
        bad[field] = 0xffffffffU;
        assert(!validFrame(bad));
    }
    puts("PASS: GL frame round trip, checksum and decoder bounds");
}
