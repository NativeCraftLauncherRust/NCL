// SPDX-License-Identifier: GPL-2.0-or-later
#include "../darwin/device/gpu/ncl_bridge.hpp"
#include "../ncl-direct/image/ncl_wire.h"
#include <cassert>
#include <cstdio>
#include <array>
#ifndef _WIN32
#include <sys/mman.h>
#include <sys/wait.h>
#include <unistd.h>
#endif

static unsigned calls;
static bool record(std::uint32_t serial, std::uint32_t angle) noexcept
{
    ++calls;
    return serial != 0 && angle < 360000;
}

static ncl::bridge::Scene copied;
static bool recordMesh(std::uint32_t, std::uint32_t, const ncl::bridge::Scene& scene) noexcept
{
    copied = scene;
    return true;
}

int main(int argc, char** argv)
{
    using namespace ncl::bridge;
    std::array<std::uint32_t, 1024> local {};
    auto *p = local.data();
    assert(!consume(p, pageBytes, record));
    ncl_submit(p, 1, 90);
    assert(!consume(nullptr, pageBytes, record));
    assert(!consume(p, pageBytes, nullptr));
    assert(!consume(p, 63, record));
    assert(!consume(reinterpret_cast<char*>(p) + 1, pageBytes, record));
    assert(consume(p, pageBytes, record) && ncl_response(p, 1) == 1);
    assert(!consume(p, pageBytes, record) && ncl_response(p, 2) == 0);
    for (int word : {2, 3, 5, 6, 7}) {
        ncl_submit(p, 2, 3000);
        p[word] ^= 1;
        assert(consume(p, pageBytes, record) && ncl_response(p, 2) == 2);
    }
    ncl_submit(p, 3, 360000);
    assert(consume(p, pageBytes, record) && ncl_response(p, 3) == 2);
    ncl_submit(p, 4, 0);
    assert(consume(p, pageBytes, [](std::uint32_t, std::uint32_t) noexcept { return false; }));
    assert(ncl_response(p, 4) == 3 && calls == 1);
    std::puts("PASS: bounds, protocol, stale ACK, malformed and busy");
    meshSink.store(recordMesh);
    ncl_submit_mesh(p, 10, 45000);
    assert(consume(p, pageBytes, record, meshBytes) && ncl_response(p, 10) == 1);
    auto bad = copied;
    bad[42] = 8;
    assert(!validScene(bad));
    bad = copied;
    bad[2] = 0x7fc00000;
    assert(!validScene(bad));
    bad = copied;
    bad[1] = 0;
    assert(!validScene(bad));
    ncl_submit_mesh(p, 11, 0);
    p[127] ^= 1;
    assert(consume(p, pageBytes, record, meshBytes) && ncl_response(p, 11) == 2);
    assert(copied.back() != p[127]);
    ncl_submit_mesh(p, 12, 0);
    assert(consume(p, pageBytes, record) && ncl_response(p, 12) == 2);
    if (argc == 2) {
        auto *out = std::fopen(argv[1], "wb");
        assert(out && std::fwrite(copied.data(), 1, sizeof(copied), out) == 448);
        std::fclose(out);
    }
    std::puts("PASS: mesh bounds, snapshot, length and checksum");
#ifndef _WIN32
    // Two processes, real MAP_SHARED memory. Pipes model only the virtio doorbell and fence.
    alarm(20);
    void *mapped = mmap(nullptr, pageBytes, PROT_READ | PROT_WRITE, MAP_ANONYMOUS | MAP_SHARED, -1, 0);
    assert(mapped != MAP_FAILED);
    p = static_cast<std::uint32_t*>(mapped);
    int request[2], reply[2];
    assert(pipe(request) == 0 && pipe(reply) == 0);
    pid_t child = fork();
    assert(child >= 0);
    char bell = '!';
    if (child == 0) {
        close(request[0]); close(reply[1]);
        for (unsigned i = 1; i <= 10000; ++i) {
            if (i % 2) ncl_submit_mesh(p, i, i * 3000 % 360000);
            else ncl_submit(p, i, i * 3000 % 360000);
            assert(write(request[1], &bell, 1) == 1 && read(reply[0], &bell, 1) == 1);
            assert(ncl_response(p, i) == 1);
        }
        _exit(0);
    }
    close(request[1]); close(reply[0]);
    for (unsigned i = 1; i <= 10000; ++i) {
        assert(read(request[0], &bell, 1) == 1);
        assert(p[4] == i && p[5] == i * 3000 % 360000);
        assert(consume(p, pageBytes, record, i % 2 ? meshBytes : messageBytes));
        assert(write(reply[1], &bell, 1) == 1);
    }
    int status = 0;
    assert(waitpid(child, &status, 0) == child && WIFEXITED(status) && WEXITSTATUS(status) == 0);
    assert(calls == 5001);
    munmap(mapped, pageBytes);
    std::puts("PASS: 10000 cross-process shared-memory round trips");
#endif
}
