// SPDX-License-Identifier: GPL-2.0-or-later
#pragma once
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
