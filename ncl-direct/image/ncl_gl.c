// SPDX-License-Identifier: GPL-2.0-or-later
#include "ncl_platform.h"
#include <math.h>
#include <stdlib.h>
#include "ncl_stream.h"
#include <string.h>

enum { WORDS = 1008, MAX_VERT = 96, SLOTS = 16, STACK = 32, BUFFER = 16384 };
typedef struct {
    float x, y, z, w, u, v, color[4];
} Vertex;
_Static_assert(sizeof(Vertex) == 40, "v3 vertex stride");
typedef struct {
    float m[16];
} Matrix;
typedef struct {
    unsigned size;
    unsigned char bytes[BUFFER];
} Buffer;
typedef struct {
    unsigned w, h, *pixels;
} Texture;
typedef struct {
    GLuint id;
    int n, stride;
    uintptr_t offset;
    GLenum type;
    int enabled;
} Attribute;
typedef struct {
    uint32_t small[WORDS], *packet;
    size_t capacity;
    Matrix matrices[2][STACK];
    unsigned top[2], mode, error, flags, primitive, count, clear;
    int ready, recording, inBegin, blendConfigured;
    Vertex current, vertices[MAX_VERT];
    Buffer buffers[SLOTS];
    Texture textures[SLOTS];
    unsigned usedBuffer[SLOTS], usedTexture[SLOTS], array, element, texture;
    Attribute attr[3];
} Context;
static _Thread_local Context c;
static const Matrix identity = {{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}};

void nclGLReset(void) {
    for (unsigned i = 0; i < SLOTS; ++i)
        free(c.textures[i].pixels);
    memset(&c, 0, sizeof c);
    c.packet = c.small;
    c.capacity = WORDS;
    c.matrices[0][0] = c.matrices[1][0] = identity;
    for (int i = 0; i < 4; ++i)
        c.current.color[i] = 1;
    c.ready = 1;
    c.flags = 2; // depth mask
}
static void fail(unsigned code) {
    if (!c.error)
        c.error = code;
}
static int outside(void) {
    if (!c.ready)
        nclGLReset();
    if (!c.inBegin)
        return 1;
    fail(GL_INVALID_OPERATION);
    return 0;
}
GLenum glGetError(void) {
    unsigned e = c.error;
    c.error = 0;
    return e;
}
static float clamp(float f) {
    return fmaxf(0, fminf(1, f));
}
static unsigned colorByte(float f) {
    return (unsigned)(clamp(f) * 255.f + .5f);
}
void glClearColor(GLfloat r, GLfloat g, GLfloat b, GLfloat a) {
    if (outside())
        c.clear = colorByte(r) | colorByte(g) << 8 | colorByte(b) << 16 | colorByte(a) << 24;
}
void glClear(GLbitfield mask) {
    if (!outside())
        return;
    if (mask != (GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT)) {
        fail(GL_INVALID_VALUE);
        return;
    }
    memset(c.packet, 0, c.capacity == WORDS ? sizeof c.small : 16);
    c.packet[0] = 4;
    c.packet[1] = c.clear;
    c.recording = 1;
}
static unsigned cap(GLenum key) {
    switch (key) {
    case GL_DEPTH_TEST:
        return 1;
    case GL_BLEND:
        return 4;
    case GL_TEXTURE_2D:
        return 8;
    default:
        fail(GL_INVALID_ENUM);
        return 0;
    }
}
void glEnable(GLenum k) {
    if (outside())
        c.flags |= cap(k);
}
void glDisable(GLenum k) {
    if (outside())
        c.flags &= ~cap(k);
}
GLboolean glIsEnabled(GLenum k) {
    return outside() && (c.flags & cap(k));
}
void glDepthMask(GLboolean value) {
    if (outside())
        c.flags = (c.flags & ~2u) | (value ? 2u : 0u);
}
void glDepthFunc(GLenum f) {
    if (!outside())
        return;
    if (f < GL_NEVER || f > GL_ALWAYS) {
        fail(GL_INVALID_ENUM);
        return;
    }
    c.flags = (c.flags & ~112u) | (((f - GL_NEVER) ^ 1u) << 4);
}
void glBlendFunc(GLenum src, GLenum dst) {
    if (!outside())
        return;
    if (src == GL_SRC_ALPHA && dst == GL_ONE_MINUS_SRC_ALPHA)
        c.blendConfigured = 1;
    else if (src == GL_ONE && dst == GL_ZERO)
        c.blendConfigured = 0;
    else
        fail(GL_INVALID_ENUM);
}
static Matrix* matrix(void) {
    return &c.matrices[c.mode][c.top[c.mode]];
}
void glMatrixMode(GLenum mode) {
    if (!outside())
        return;
    if (mode != GL_MODELVIEW && mode != GL_PROJECTION) {
        fail(GL_INVALID_ENUM);
        return;
    }
    c.mode = mode == GL_PROJECTION;
}
void glLoadIdentity(void) {
    if (outside())
        *matrix() = identity;
}
void glLoadMatrixf(const GLfloat* a) {
    if (outside())
        memcpy(matrix()->m, a, 64);
}
void glPushMatrix(void) {
    if (!outside())
        return;
    if (c.top[c.mode] + 1 == STACK) {
        fail(GL_STACK_OVERFLOW);
        return;
    }
    Matrix old = *matrix();
    ++c.top[c.mode];
    *matrix() = old;
}
void glPopMatrix(void) {
    if (!outside())
        return;
    if (!c.top[c.mode]) {
        fail(GL_STACK_UNDERFLOW);
        return;
    }
    --c.top[c.mode];
}
static void transform(float* out, const float* a, const float* p) {
    for (int j = 0; j < 4; ++j)
        out[j] = a[j] * p[0] + a[j + 4] * p[1] + a[j + 8] * p[2] + a[j + 12] * p[3];
}
void glMultMatrixf(const GLfloat* v) {
    if (!outside())
        return;
    Matrix tmp;
    for (int i = 0; i < 16; i += 4)
        transform(tmp.m + i, matrix()->m, v + i);
    *matrix() = tmp;
}
void glTranslatef(GLfloat x, GLfloat y, GLfloat z) {
    Matrix m = identity;
    m.m[12] = x;
    m.m[13] = y;
    m.m[14] = z;
    glMultMatrixf(m.m);
}
void glScalef(GLfloat x, GLfloat y, GLfloat z) {
    Matrix m = identity;
    m.m[0] = x;
    m.m[5] = y;
    m.m[10] = z;
    glMultMatrixf(m.m);
}
void glRotatef(GLfloat angle, GLfloat x, GLfloat y, GLfloat z) {
    float len = sqrtf(x * x + y * y + z * z);
    if (!len)
        return;
    x /= len;
    y /= len;
    z /= len;
    float a = angle * .01745329252f, s = sinf(a), k = cosf(a), t = 1 - k;
    float m[] = {k + x * x * t, y * x * t + z * s, z * x * t - y * s, 0, x * y * t - z * s,
        k + y * y * t, z * y * t + x * s, 0, x * z * t + y * s, y * z * t - x * s, k + z * z * t, 0,
        0, 0, 0, 1};
    glMultMatrixf(m);
}
void glOrtho(GLdouble l, GLdouble r, GLdouble b, GLdouble t, GLdouble n, GLdouble f) {
    if (l == r || b == t || n == f) {
        fail(GL_INVALID_VALUE);
        return;
    }
    float m[] = {2 / (r - l), 0, 0, 0, 0, 2 / (t - b), 0, 0, 0, 0, -2 / (f - n), 0,
        -(r + l) / (r - l), -(t + b) / (t - b), -(f + n) / (f - n), 1};
    glMultMatrixf(m);
}

static void names(int n, GLuint* out, unsigned* used) {
    if (!outside())
        return;
    if (n < 0) {
        fail(GL_INVALID_VALUE);
        return;
    }
    int freeSlots = 0;
    for (unsigned i = 1; i < SLOTS; i++)
        if (!used[i])
            ++freeSlots;
    if (n > freeSlots) {
        fail(GL_OUT_OF_MEMORY);
        return;
    }
    for (unsigned i = 1; i < SLOTS && n; i++)
        if (!used[i]) {
            used[i] = 1;
            *out++ = i;
            --n;
        }
}
void glGenBuffers(GLsizei n, GLuint* out) {
    names(n, out, c.usedBuffer);
}
void glGenTextures(GLsizei n, GLuint* out) {
    names(n, out, c.usedTexture);
}
static unsigned* binding(GLenum target) {
    if (target == GL_ARRAY_BUFFER)
        return &c.array;
    if (target == GL_ELEMENT_ARRAY_BUFFER)
        return &c.element;
    fail(GL_INVALID_ENUM);
    return NULL;
}
void glBindBuffer(GLenum target, GLuint id) {
    if (!outside())
        return;
    unsigned* slot = binding(target);
    if (!slot)
        return;
    if (id >= SLOTS || (id && !c.usedBuffer[id])) {
        fail(GL_INVALID_OPERATION);
        return;
    }
    *slot = id;
}
void glDeleteBuffers(GLsizei n, const GLuint* ids) {
    if (!outside())
        return;
    if (n < 0) {
        fail(GL_INVALID_VALUE);
        return;
    }
    for (int i = 0; i < n; ++i) {
        unsigned id = ids[i];
        if (!id || id >= SLOTS)
            continue;
        if (c.array == id)
            c.array = 0;
        if (c.element == id)
            c.element = 0;
        for (int j = 0; j < 3; j++)
            if (c.attr[j].id == id)
                c.attr[j].id = 0;
        c.buffers[id].size = c.usedBuffer[id] = 0;
    }
}
static Buffer* bound(GLenum target) {
    unsigned* id = binding(target);
    if (!id)
        return NULL;
    if (!*id) {
        fail(GL_INVALID_OPERATION);
        return NULL;
    }
    return &c.buffers[*id];
}
void glBufferData(GLenum target, GLsizeiptr size, const void* data, GLenum usage) {
    if (!outside())
        return;
    Buffer* b = bound(target);
    if (!b)
        return;
    if (usage != GL_STATIC_DRAW && usage != GL_DYNAMIC_DRAW && usage != GL_STREAM_DRAW) {
        fail(GL_INVALID_ENUM);
        return;
    }
    if (size < 0 || size > BUFFER) {
        fail(GL_INVALID_VALUE);
        return;
    }
    b->size = (unsigned)size;
    if (data)
        memcpy(b->bytes, data, size);
    else
        memset(b->bytes, 0, size);
}
void glBufferSubData(GLenum target, GLintptr off, GLsizeiptr size, const void* data) {
    if (!outside())
        return;
    Buffer* b = bound(target);
    if (!b)
        return;
    if (off < 0 || size < 0 || off > b->size || size > b->size - off || !data) {
        fail(GL_INVALID_VALUE);
        return;
    }
    memcpy(b->bytes + off, data, size);
}
void glBindTexture(GLenum target, GLuint id) {
    if (!outside())
        return;
    if (target != GL_TEXTURE_2D) {
        fail(GL_INVALID_ENUM);
        return;
    }
    if (id >= SLOTS || (id && !c.usedTexture[id])) {
        fail(GL_INVALID_OPERATION);
        return;
    }
    c.texture = id;
}
void glDeleteTextures(GLsizei n, const GLuint* ids) {
    if (!outside())
        return;
    if (n < 0) {
        fail(GL_INVALID_VALUE);
        return;
    }
    for (int i = 0; i < n; ++i) {
        unsigned id = ids[i];
        if (!id || id >= SLOTS)
            continue;
        if (c.texture == id)
            c.texture = 0;
        free(c.textures[id].pixels);
        c.textures[id] = (Texture){0};
        c.usedTexture[id] = 0;
    }
}
void glTexParameteri(GLenum target, GLenum key, GLint value) {
    if (!outside())
        return;
    if (target == GL_TEXTURE_2D &&
        (((key == GL_TEXTURE_MIN_FILTER || key == GL_TEXTURE_MAG_FILTER) && value == GL_NEAREST) ||
            ((key == GL_TEXTURE_WRAP_S || key == GL_TEXTURE_WRAP_T) && value == GL_CLAMP_TO_EDGE)))
        return;
    fail(GL_INVALID_ENUM);
}
void glTexImage2D(GLenum t, GLint level, GLint internal, GLsizei w, GLsizei h, GLint border,
    GLenum format, GLenum type, const void* data) {
    if (!outside())
        return;
    if (t != GL_TEXTURE_2D || format != GL_RGBA || type != GL_UNSIGNED_BYTE ||
        (internal != GL_RGBA8 && internal != GL_RGBA)) {
        fail(GL_INVALID_ENUM);
        return;
    }
    int limit = c.capacity > WORDS ? 2048 : 16;
    if (level || border || w <= 0 || w > limit || h <= 0 || h > limit) {
        fail(GL_INVALID_VALUE);
        return;
    }
    Texture* tex = &c.textures[c.texture];
    unsigned* fresh = malloc((size_t)w * h * 4);
    if (!fresh) {
        fail(GL_OUT_OF_MEMORY);
        return;
    }
    free(tex->pixels);
    tex->pixels = fresh;
    tex->w = w;
    tex->h = h;
    if (data)
        memcpy(tex->pixels, data, w * h * 4);
    else
        memset(tex->pixels, 0, w * h * 4);
}
void glTexSubImage2D(GLenum t, GLint level, GLint x, GLint y, GLsizei w, GLsizei h, GLenum format,
    GLenum type, const void* data) {
    if (!outside())
        return;
    Texture* tex = &c.textures[c.texture];
    if (t != GL_TEXTURE_2D || format != GL_RGBA || type != GL_UNSIGNED_BYTE) {
        fail(GL_INVALID_ENUM);
        return;
    }
    if (level || !data || x < 0 || y < 0 || w < 0 || h < 0 || w > (int)tex->w - x ||
        h > (int)tex->h - y) {
        fail(GL_INVALID_VALUE);
        return;
    }
    for (int i = 0; i < h; i++)
        memcpy(tex->pixels + (i + y) * tex->w + x, (const unsigned char*)data + i * w * 4, w * 4);
}
static int modeSize(GLenum mode) {
    if (mode == GL_TRIANGLES)
        return 3;
    if (mode == GL_QUADS)
        return 4;
    fail(GL_INVALID_ENUM);
    return 0;
}
static void emit(Vertex input) {
    if (c.count >= MAX_VERT) {
        fail(GL_OUT_OF_MEMORY);
        return;
    }
    float v[] = {input.x, input.y, input.z, input.w}, eye[4], clip[4];
    transform(eye, c.matrices[0][c.top[0]].m, v);
    transform(clip, c.matrices[1][c.top[1]].m, eye);
    input.x = clip[0];
    input.y = clip[1];
    input.z = clip[2];
    input.w = clip[3];
    c.vertices[c.count++] = input;
}
static void draw(GLenum mode) {
    unsigned group = modeSize(mode);
    if (!group || !c.recording) {
        fail(GL_INVALID_OPERATION);
        return;
    }
    unsigned n = c.count / group * (group == 4 ? 6 : 3);
    if (!n || c.error)
        return;
    Texture* tex = &c.textures[c.texture];
    unsigned w = 1, h = 1;
    if (c.flags & 8) {
        if (!tex->w) {
            fail(GL_INVALID_OPERATION);
            return;
        }
        w = tex->w;
        h = tex->h;
    }
    unsigned pos = c.packet[0], end = pos + 4 + n * 10 + w * h;
    if (end > c.capacity || c.packet[2] >= (c.capacity == WORDS ? 28u : 1024u)) {
        fail(GL_OUT_OF_MEMORY);
        return;
    }
    c.packet[pos++] = n;
    c.packet[pos++] = c.blendConfigured ? c.flags : c.flags & ~4u;
    c.packet[pos++] = w;
    c.packet[pos++] = h;
    const unsigned quad[] = {0, 1, 2, 0, 2, 3};
    for (unsigned i = 0; i < n; i++) {
        const Vertex* v = &c.vertices[group == 3 ? i : i / 6 * 4 + quad[i % 6]];
        memcpy(c.packet + pos, v, sizeof *v);
        pos += 10;
    }
    if (c.flags & 8)
        memcpy(c.packet + pos, tex->pixels, w * h * 4);
    else
        c.packet[pos] = 0xffffffffu;
    c.packet[0] = end;
    ++c.packet[2];
}
void glBegin(GLenum mode) {
    if (!outside() || !modeSize(mode))
        return;
    c.primitive = mode;
    c.inBegin = 1;
    c.count = 0;
}
void glEnd(void) {
    if (!c.inBegin) {
        fail(GL_INVALID_OPERATION);
        return;
    }
    c.inBegin = 0;
    draw(c.primitive);
}
void glColor4f(GLfloat r, GLfloat g, GLfloat b, GLfloat a) {
    if (!c.ready)
        nclGLReset();
    float color[] = {clamp(r), clamp(g), clamp(b), clamp(a)};
    memcpy(c.current.color, color, sizeof color);
}
void glColor3f(GLfloat r, GLfloat g, GLfloat b) {
    glColor4f(r, g, b, 1);
}
void glColor4ub(GLubyte r, GLubyte g, GLubyte b, GLubyte a) {
    glColor4f(r / 255.f, g / 255.f, b / 255.f, a / 255.f);
}
void glTexCoord2f(GLfloat u, GLfloat v) {
    if (!c.ready)
        nclGLReset();
    c.current.u = u;
    c.current.v = v;
}
void glVertex3f(GLfloat x, GLfloat y, GLfloat z) {
    if (!c.inBegin) {
        fail(GL_INVALID_OPERATION);
        return;
    }
    Vertex v = c.current;
    v.x = x;
    v.y = y;
    v.z = z;
    v.w = 1;
    emit(v);
}
void glVertex2f(GLfloat x, GLfloat y) {
    glVertex3f(x, y, 0);
}
static void enableArray(GLenum key, int value) {
    if (!outside())
        return;
    if (key == GL_VERTEX_ARRAY)
        c.attr[0].enabled = value;
    else if (key == GL_TEXTURE_COORD_ARRAY)
        c.attr[1].enabled = value;
    else if (key == GL_COLOR_ARRAY)
        c.attr[2].enabled = value;
    else
        fail(GL_INVALID_ENUM);
}
void glEnableClientState(GLenum key) {
    enableArray(key, 1);
}
void glDisableClientState(GLenum key) {
    enableArray(key, 0);
}
static void pointer(int i, int n, GLenum type, int stride, const void* ptr) {
    if (!outside())
        return;
    if (!c.array) {
        fail(GL_INVALID_OPERATION);
        return;
    }
    if (type != GL_FLOAT && !(i == 2 && type == GL_UNSIGNED_BYTE)) {
        fail(GL_INVALID_ENUM);
        return;
    }
    if (n < (i == 2 ? 3 : 2) || n > (i == 1 ? 2 : 4) || stride < 0) {
        fail(GL_INVALID_VALUE);
        return;
    }
    c.attr[i] = (Attribute){c.array, n, stride ? stride : n * (type == GL_FLOAT ? 4 : 1),
        (uintptr_t)ptr, type, c.attr[i].enabled};
}
void glVertexPointer(GLint n, GLenum t, GLsizei s, const void* p) {
    pointer(0, n, t, s, p);
}
void glTexCoordPointer(GLint n, GLenum t, GLsizei s, const void* p) {
    pointer(1, n, t, s, p);
}
void glColorPointer(GLint n, GLenum t, GLsizei s, const void* p) {
    pointer(2, n, t, s, p);
}
static int attribute(Attribute a, unsigned index, float* dst) {
    Buffer* b = &c.buffers[a.id];
    unsigned size = a.n * (a.type == GL_FLOAT ? 4 : 1);
    if (!a.id || !a.stride || a.offset > b->size || size > b->size - a.offset ||
        index > (b->size - a.offset - size) / (unsigned)a.stride)
        return 0;
    const unsigned char* p = b->bytes + a.offset + index * (unsigned)a.stride;
    if (a.type == GL_FLOAT)
        memcpy(dst, p, size);
    else
        for (int i = 0; i < a.n; i++)
            dst[i] = p[i] / 255.f;
    return 1;
}
static void arrays(GLenum mode, int first, int n, unsigned width, uintptr_t offset) {
    if (!outside() || !modeSize(mode))
        return;
    if (n < 0 || first < 0) {
        fail(GL_INVALID_VALUE);
        return;
    }
    if (n > MAX_VERT) {
        fail(GL_OUT_OF_MEMORY);
        return;
    }
    Buffer* b = &c.buffers[c.element];
    if (!c.attr[0].enabled ||
        (width && (!c.element || offset > b->size || (unsigned)n > (b->size - offset) / width))) {
        fail(GL_INVALID_OPERATION);
        return;
    }
    c.count = 0;
    for (int i = 0; i < n; i++) {
        unsigned index = (unsigned)first + i;
        if (width) {
            index = 0;
            memcpy(&index, b->bytes + offset + i * width, width);
        }
        Vertex v = c.current;
        float xyz[] = {0, 0, 0, 1}, uv[] = {v.u, v.v};
        if (c.attr[2].enabled)
            v.color[3] = 1;
        if (!attribute(c.attr[0], index, xyz) ||
            (c.attr[1].enabled && !attribute(c.attr[1], index, uv)) ||
            (c.attr[2].enabled && !attribute(c.attr[2], index, v.color))) {
            fail(GL_INVALID_OPERATION);
            return;
        }
        v.x = xyz[0];
        v.y = xyz[1];
        v.z = xyz[2];
        v.w = xyz[3];
        v.u = uv[0];
        v.v = uv[1];
        emit(v);
    }
    draw(mode);
}
void glDrawArrays(GLenum mode, GLint first, GLsizei n) {
    arrays(mode, first, n, 0, 0);
}
void glDrawElements(GLenum mode, GLsizei n, GLenum type, const void* p) {
    unsigned width = type == GL_UNSIGNED_SHORT ? 2
        : type == GL_UNSIGNED_INT              ? 4
        : type == GL_UNSIGNED_BYTE             ? 1
                                               : 0;
    if (!width) {
        fail(GL_INVALID_ENUM);
        return;
    }
    arrays(mode, 0, n, width, (uintptr_t)p);
}
int nclGLSubmit(uint32_t* page, uint32_t serial) {
    if (!outside() || !serial || !page || !c.recording || c.error)
        return 0;
    page[0] = 0x324c434e;
    page[1] = 0x4752424d;
    page[2] = 3;
    page[3] = 4096;
    page[5] = 0;
    page[7] = 3;
    page[8] = page[9] = 0;
    if (c.capacity != WORDS)
        return 0;
    memcpy(page + 16, c.packet, sizeof c.small);
    unsigned hash = serial ^ page[0];
    for (unsigned i = 16; i < 1024; i++)
        hash = (hash ^ page[i]) * 16777619U;
    page[6] = hash;
    c.recording = 0;
    __atomic_store_n(page + 4, serial, __ATOMIC_RELEASE);
    return 1;
}

// Caller owns the mapping until EndStream. Reset also releases texture storage.
int nclGLBeginStream(uint32_t* mapping, size_t bytes) {
    if (!mapping || bytes <= 4096 || bytes > NCL_STREAM_MAX || bytes % 4)
        return 0;
    nclGLReset();
    c.packet = mapping + 16;
    c.capacity = bytes / 4 - 16;
    return 1;
}
size_t nclGLEndStream(uint32_t serial) {
    size_t length = 0;
    if (outside() && c.capacity > WORDS && c.recording && !c.error)
        length = ncl_seal(c.packet - 16, serial);
    nclGLReset();
    return length;
}
