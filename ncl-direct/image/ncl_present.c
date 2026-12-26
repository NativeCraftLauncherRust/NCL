// SPDX-License-Identifier: GPL-2.0-or-later
#define _GNU_SOURCE
#include "ncl_drm.h"
#include "ncl_wire.h"
#include "ncl_stream.h"
#include <jni.h>
#include <stdlib.h>

// Slots 0..2 belong to the Java transfer queue. Slot 3 belongs to telemetry.
struct mapping {
    int gpu;
    uint32_t *page, handle;
    size_t capacity;
};
static struct mapping slots[4];
static uint32_t sequence[2];

static void release_mapping(struct mapping *m) {
    if (m->page)
        munmap(m->page, m->capacity);
    if (m->capacity && m->gpu >= 0)
        close(m->gpu);
    m->gpu = -1;
    m->page = NULL;
    m->capacity = 0;
}

static int allocate(struct mapping *m, size_t size) {
    if (m->capacity >= size)
        return 1;
    release_mapping(m);
    m->gpu = open_gpu();
    if (m->gpu < 0)
        return 0;
    struct drm_virtgpu_resource_create bo = {.target = 0,
        .format = 64,
        .bind = 1u << 17,
        .width = (uint32_t)size,
        .height = 1,
        .depth = 1,
        .array_size = 1,
        .size = (uint32_t)size};
    if (call(m->gpu, DRM_IOCTL_VIRTGPU_RESOURCE_CREATE, &bo))
        goto fail;
    m->handle = bo.bo_handle;
    struct drm_virtgpu_map map = {.handle = m->handle};
    if (call(m->gpu, DRM_IOCTL_VIRTGPU_MAP, &map))
        goto fail;
    void* mem = mmap(NULL, size, PROT_READ | PROT_WRITE, MAP_SHARED, m->gpu, map.offset);
    if (mem == MAP_FAILED)
        goto fail;
    m->capacity = size;
    m->page = mem;
    return 1;
fail:
    close(m->gpu);
    return 0;
}
JNIEXPORT jobject JNICALL Java_ncl_Present_reserve(JNIEnv* env, jclass type, jint slot, jint w, jint h) {
    if ((unsigned)slot >= 3) return NULL;
    struct mapping *m = slots + slot;
    (void)type;
    if (w < 1 || h < 1 || w > 2048 || h > 2048)
        return NULL;
    size_t bytes = NCL_PIXELS_OFFSET + (size_t)w * h * 4;
    size_t aligned = (bytes + 4095) & ~(size_t)4095;
    if (!allocate(m, aligned < 8192 ? 8192 : aligned) || !ncl_blit(m->page, m->capacity, w, h))
        return NULL;
    return (*env)->NewDirectByteBuffer(
        env, (unsigned char*)m->page + NCL_PIXELS_OFFSET, (jlong)w * h * 4);
}
JNIEXPORT jobject JNICALL Java_ncl_Direct_commands(JNIEnv* env, jclass type, jint slot) {
    if ((unsigned)slot >= 3) return NULL;
    struct mapping *m = slots + slot;
    (void)type;
    if (!allocate(m, NCL_STREAM_MAX))
        return NULL;
    return (*env)->NewDirectByteBuffer(env, m->page + 16, NCL_STREAM_MAX - 64);
}
static jint transfer(int slot) {
    struct mapping *m = slots + slot;
    if (!m->page || m->page[16] > (m->capacity - 64)/4)
        return 0;
    uint32_t serial = ++sequence[slot == 3];
    if (!serial) serial = ++sequence[slot == 3];
    size_t size = ncl_seal(m->page, serial);
    if (!size || size > m->capacity)
        return 0;
    if (slot == 3) m->page[7] = 7;
    struct drm_virtgpu_3d_transfer_to_host tx = {
        .bo_handle = m->handle, .box = {.w = (uint32_t)size, .h = 1, .d = 1}};
    struct drm_virtgpu_3d_wait wait = {.handle = m->handle};
    if (call(m->gpu, DRM_IOCTL_VIRTGPU_TRANSFER_TO_HOST, &tx) ||
        call(m->gpu, DRM_IOCTL_VIRTGPU_WAIT, &wait))
        return 0;
    return (jint)ncl_response(m->page, serial);
}

JNIEXPORT jint JNICALL Java_ncl_Present_send(JNIEnv* env, jclass type, jint slot) {
    (void)env;
    (void)type;
    return (unsigned)slot < 3 ? transfer(slot) : 0;
}
JNIEXPORT jint JNICALL Java_ncl_Monitor_report(JNIEnv* env, jclass type, jintArray values) {
    (void)type;
    struct mapping *m = slots + 3;
    if ((*env)->GetArrayLength(env,values) != 12 || !allocate(m,8192)) return 0;
    m->page[16] = 13;
    (*env)->GetIntArrayRegion(env,values,0,12,(jint*)(m->page+17));
    return transfer(3);
}
