// SPDX-License-Identifier: GPL-2.0-or-later
#include "../darwin/device/gpu/ncl_stream.hpp"
#include "../ncl-direct/image/ncl_stream.h"
#include <cassert>
#include <cstdio>

struct Part {
    void* iov_base;
    size_t iov_len;
};
static unsigned received;
static bool present(uint32_t seq, std::span<const uint32_t> data) noexcept {
    ++received;
    return seq && data[2] == 1 && data[6] * data[7] + 68 == data.size();
}
int main(int argc, char** argv) {
    using namespace ncl::bridge;
    static_assert(maxStream == NCL_STREAM_MAX);
    streamSink.store(present);
    std::vector<uint32_t> page(maxStream / 4);
    assert(!ncl_blit(page.data(), maxStream, 2049, 4));
    assert(!ncl_blit(page.data(), 4096, 64, 64));
    for (auto w : {854u, 2048u}) {
        const unsigned h = w == 854 ? 480 : 2048;
        assert(ncl_blit(page.data(), maxStream, w, h));
        for (unsigned y = 0; y < h; ++y)
            for (unsigned x = 0; x < w; ++x)
                page[84 + y * w + x] = y < h / 2 ? 0xff0000ffU : 0xffff0000U;
        auto size = ncl_seal(page.data(), w);
        std::vector<Part> parts;
        for (unsigned off = 0; off < size; off += 4096)
            parts.push_back({page.data() + off / 4, 4096});
        assert(consumeStream(parts, size) && page[8] == w && page[9] == 1);
        if (argc == 2 && w == 854) {
            auto* file = std::fopen(argv[1], "wb");
            assert(file && std::fwrite(page.data() + 16, 1, size - 64, file) == size - 64);
            std::fclose(file);
        }
        page[8] = 0;
        page[1027] ^= 1;
        assert(consumeStream(parts, size) && page[9] == 2);
        page[8] = 0;
        parts.pop_back();
        assert(consumeStream(parts, size) && page[9] == 2);
        std::printf("PASS: %ux%u, %zu bytes, fragmented, corrupt and truncated\n", w, h, size);
    }
    assert(received == 2);
    statsSink.store(+[](uint32_t, std::span<const uint32_t> data) noexcept {
        return data.size()==13 && data[1]==60;
    });
    page[16]=13;
    page[17]=60;
    auto bytes=ncl_seal(page.data(),42);
    page[7]=7;
    std::vector<Part> metrics{{page.data(),64},{page.data()+16,52}};
    assert(consumeStream(metrics,bytes) && page[9]==1 && received==2);
    page[8]=0;
    page[17]++;
    assert(consumeStream(metrics,bytes) && page[9]==2);
    assert(!consumeStream(metrics,bytes+4));
    std::puts("PASS: separate metrics channel, length and checksum");
    std::vector<uint32_t> packet(133);
    packet[0]=133;
    packet[2]=2;
    packet[3]=(480u<<16)|854;
    packet[4]=packet[69]=6;
    packet[5]=128;
    packet[6]=packet[7]=packet[72]=1;
    assert(validFrame(packet,true) && !validFrame(packet));
    packet[72]=2;
    assert(!validFrame(packet,true));
    packet[72]=0;
    assert(!validFrame(packet,true));
    packet.resize(101);
    packet[0]=101;
    packet[2]=1;
    packet[5]=256;
    assert(validFrame(packet,true));
    packet[8]=0x7fc00000;
    assert(!validFrame(packet,true));
    packet[8]=0;
    packet[0]=100;
    assert(!validFrame(packet,true));
    std::puts("PASS: GPU matrix bounds and non-finite rejection");
    std::puts("PASS: direct texture references and invalid indices");
}
