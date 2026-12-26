// SPDX-License-Identifier: GPL-2.0-or-later
#include "../ncl-direct/image/ncl_platform.h"
#include <assert.h>
#include <stdio.h>
#include <string.h>
#ifdef NCL_REFERENCE
#include <GL/osmesa.h>
#include <stdlib.h>
extern void nclDrawDemo(float rotation);
int main(void) {
    OSMesaContext ctx = OSMesaCreateContextExt(OSMESA_RGBA, 24, 0, 0, NULL);
    unsigned char pixels[128 * 128 * 4];
    assert(ctx && OSMesaMakeCurrent(ctx, pixels, GL_UNSIGNED_BYTE, 128, 128));
    nclDrawDemo(0);
    glFinish();
    assert(glGetError() == GL_NO_ERROR);
    const int samples[][6] = {{3, 3, 10, 20, 31, 255}, {32, 32, 0, 0, 255, 255},
        {64, 32, 255, 255, 0, 255}, {32, 64, 255, 0, 0, 255}, {74, 70, 0, 255, 0, 255},
        {94, 94, 180, 40, 210, 255}, {64, 64, 128, 255, 128, 191}};
    for (unsigned i = 0; i < sizeof samples / sizeof samples[0]; ++i) {
        const int* s = samples[i];
        const unsigned char* p = pixels + 4 * ((127 - s[1]) * 128 + s[0]);
        for (int j = 0; j < 4; j++)
            assert(abs((int)p[j] - s[j + 2]) <= 1);
    }
    OSMesaDestroyContext(ctx);
    puts("PASS: Mesa OpenGL reference, seven RGBA samples");
}
#else
int main(int argc, char** argv) {
    uint32_t page[1024] = {0};
    assert(nclGLDemo(page, 1, 0) && page[18] == 3);
    assert(page[20] == 6 && page[21] == 11 && page[22] == 2 && page[23] == 2);
    if (argc == 2) {
        FILE* out = fopen(argv[1], "wb");
        assert(out && fwrite(page, 1, sizeof page, out) == sizeof page);
        fclose(out);
    }
    glPopMatrix();
    assert(glGetError() == GL_STACK_UNDERFLOW);
    glEnable(0xffff);
    assert(glGetError() == GL_INVALID_ENUM);
    glBufferSubData(GL_ARRAY_BUFFER, 0, 4, page);
    assert(glGetError() == GL_INVALID_OPERATION);
    GLuint b;
    glGenBuffers(1, &b);
    glBindBuffer(GL_ARRAY_BUFFER, b);
    glBufferData(GL_ARRAY_BUFFER, 16, page, GL_STREAM_DRAW);
    glBufferSubData(GL_ARRAY_BUFFER, 14, 4, page);
    assert(glGetError() == GL_INVALID_VALUE);
    glVertexPointer(3, GL_FLOAT, 0, (const void*)12);
    glEnableClientState(GL_VERTEX_ARRAY);
    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
    glDrawArrays(GL_TRIANGLES, 0, 3);
    assert(glGetError() == GL_INVALID_OPERATION);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 17, 2, 0, GL_RGBA, GL_UNSIGNED_BYTE, page);
    assert(glGetError() == GL_INVALID_VALUE);
    for (int i = 0; i < 32; i++) {
        glBegin(GL_TRIANGLES);
        glVertex2f(0, 0);
        glVertex2f(0, 1);
        glVertex2f(1, 0);
        glEnd();
    }
    assert(!nclGLSubmit(page, 2) && glGetError() == GL_OUT_OF_MEMORY);
    for (unsigned i = 1; i <= 120; i++)
        assert(nclGLDemo(page, i, i * 3.f));
    static uint32_t stream[1024*1024], texture[256*256];
    assert(nclGLBeginStream(stream,sizeof stream));
    glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
    glEnable(GL_TEXTURE_2D);
    glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,256,256,0,GL_RGBA,GL_UNSIGNED_BYTE,texture);
    glBegin(GL_TRIANGLES);
    glVertex2f(0,0);glVertex2f(0,1);glVertex2f(1,0);glEnd();
    assert(nclGLEndStream(3)>256*256*4 && stream[2]==4);
    puts("PASS: 256x256 GL texture in streaming context");
    puts("PASS: GL commands, bounds, error state, page capacity and 120 frames");
}
#endif
