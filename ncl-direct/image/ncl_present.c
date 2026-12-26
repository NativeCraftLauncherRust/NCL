// SPDX-License-Identifier: GPL-2.0-or-later
#define _GNU_SOURCE
#include "ncl_drm.h"
#include "ncl_wire.h"
#include "ncl_stream.h"
#include <jni.h>
#include <stdlib.h>

// Only accessed from Minecraft's render thread. Do not release a mapping
// until the synchronous transfer fence returns and Java stops using its view.
static int gpu = -1;
static uint32_t* page;
static uint32_t handle, serial;
static size_t capacity;

static void release_mapping(void) {
    if (page)
        munmap(page, capacity);
    if (gpu >= 0)
        close(gpu);
    gpu = -1;
    page = NULL;
    capacity = 0;
}

static int allocate(size_t size) {
    if (capacity >= size)
        return 1;
    release_mapping();
    gpu = open_gpu();
    if (gpu < 0)
        return 0;
    struct drm_virtgpu_resource_create bo = {.target = 0,
        .format = 64,
        .bind = 1u << 17,
        .width = (uint32_t)size,
        .height = 1,
        .depth = 1,
        .array_size = 1,
        .size = (uint32_t)size};
    if (call(gpu, DRM_IOCTL_VIRTGPU_RESOURCE_CREATE, &bo))
        goto fail;
    handle = bo.bo_handle;
    struct drm_virtgpu_map map = {.handle = handle};
    if (call(gpu, DRM_IOCTL_VIRTGPU_MAP, &map))
        goto fail;
    void* mem = mmap(NULL, size, PROT_READ | PROT_WRITE, MAP_SHARED, gpu, map.offset);
    if (mem == MAP_FAILED)
        goto fail;
    capacity = size;
    page = mem;
    return 1;
fail:
    release_mapping();
    return 0;
}
JNIEXPORT jobject JNICALL Java_ncl_Present_reserve(JNIEnv* env, jclass type, jint w, jint h) {
    (void)type;
    if (w < 1 || h < 1 || w > 2048 || h > 2048)
        return NULL;
    size_t bytes = NCL_PIXELS_OFFSET + (size_t)w * h * 4;
    size_t aligned = (bytes + 4095) & ~(size_t)4095;
    if (!allocate(aligned < 8192 ? 8192 : aligned) || !ncl_blit(page, capacity, w, h))
        return NULL;
    return (*env)->NewDirectByteBuffer(
        env, (unsigned char*)page + NCL_PIXELS_OFFSET, (jlong)w * h * 4);
}
JNIEXPORT jobject JNICALL Java_ncl_Direct_commands(JNIEnv* env, jclass type) {
    (void)type;
    if (!allocate(NCL_STREAM_MAX))
        return NULL;
    return (*env)->NewDirectByteBuffer(env, page + 16, NCL_STREAM_MAX - 64);
}
JNIEXPORT jint JNICALL Java_ncl_Present_publish(JNIEnv* env, jclass type) {
    (void)env;
    (void)type;
    if (!page)
        return 0;
    if (++serial == 0)
        ++serial;
    size_t size = ncl_seal(page, serial);
    if (!size || size > capacity)
        return 0;
    struct drm_virtgpu_3d_transfer_to_host tx = {
        .bo_handle = handle, .box = {.w = (uint32_t)size, .h = 1, .d = 1}};
    struct drm_virtgpu_3d_wait wait = {.handle = handle};
    if (call(gpu, DRM_IOCTL_VIRTGPU_TRANSFER_TO_HOST, &tx) ||
        call(gpu, DRM_IOCTL_VIRTGPU_WAIT, &wait))
        return 0;
    return (jint)ncl_response(page, serial);
}
