// SPDX-License-Identifier: GPL-2.0-or-later
#define _GNU_SOURCE
#include "ncl_wire.h"
#include "ncl_gl.h"
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <unistd.h>
#include <virtgpu_drm.h>

static int call(int fd, unsigned long op, void *arg)
{
    int result;
    do { result = ioctl(fd, op, arg); } while (result < 0 && errno == EINTR);
    return result;
}

static int open_gpu(void)
{
    for (int i = 128; i < 144; ++i) {
        char path[64], name[32] = {0};
        snprintf(path, sizeof(path), "/dev/dri/renderD%d", i);
        int fd = open(path, O_RDWR | O_CLOEXEC);
        if (fd < 0) continue;
        struct drm_version version = {.name_len = sizeof(name) - 1, .name = name};
        if (call(fd, DRM_IOCTL_VERSION, &version) == 0 && !strcmp(name, "virtio_gpu"))
            return fd;
        close(fd);
    }
    return -1;
}

int main(int argc, char **argv)
{
    int mesh = argc == 2 && !strcmp(argv[1], "--mesh");
    int gl = argc == 2 && !strcmp(argv[1], "--gl");
    int fd = open_gpu();
    if (fd < 0) { fprintf(stderr, "No accessible virtio_gpu render node\n"); return 1; }
    // PIPE_BUFFER, VIRGL_FORMAT_R8_UNORM, VIRGL_BIND_CUSTOM
    struct drm_virtgpu_resource_create bo = {
        .target = 0, .format = 64, .bind = 1u << 17, .width = 4096,
        .height = 1, .depth = 1, .array_size = 1, .size = 4096
    };
    if (call(fd, DRM_IOCTL_VIRTGPU_RESOURCE_CREATE, &bo)) { perror("create"); return 1; }
    struct drm_virtgpu_map map = {.handle = bo.bo_handle};
    if (call(fd, DRM_IOCTL_VIRTGPU_MAP, &map)) { perror("map"); return 1; }
    uint32_t *page = mmap(NULL, 4096, PROT_READ | PROT_WRITE, MAP_SHARED, fd, map.offset);
    if (page == MAP_FAILED) { perror("mmap"); return 1; }
    struct drm_virtgpu_3d_transfer_to_host tx = {
        .bo_handle = bo.bo_handle, .box = {.w = gl ? 4096u : (mesh ? 512u : 64u), .h = 1, .d = 1}
    };
    struct drm_virtgpu_3d_wait wait = {.handle = bo.bo_handle};
    unsigned accepted = 0;
    for (uint32_t seq = 1; seq <= 120; ++seq) {
        if (gl) {
            if (!nclGLDemo(page, seq, (float)(seq * 3))) {
                fprintf(stderr, "OpenGL command recording failed\n");
                return 1;
            }
        } else if (mesh) ncl_submit_mesh(page, seq, seq * 3000 % 360000);
        else ncl_submit(page, seq, seq * 3000 % 360000);
        if (call(fd, DRM_IOCTL_VIRTGPU_TRANSFER_TO_HOST, &tx) ||
            call(fd, DRM_IOCTL_VIRTGPU_WAIT, &wait)) { perror("virtio fence"); return 1; }
        uint32_t result = ncl_response(page, seq);
        if (result == 1) ++accepted;
        else if (result != 3) {
            fprintf(stderr, "NCL bridge: seq=%u status=%u (0=no ACK, 2=bad packet)\n", seq, result);
            return 1;
        }
        usleep(33333);
    }
    munmap(page, 4096);
    close(fd);
    printf("Metal bridge: %u/120 accepted, %u busy\n", accepted, 120 - accepted);
    return accepted ? 0 : 1;
}
