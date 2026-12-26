// SPDX-License-Identifier: GPL-2.0-or-later
#include "ncl_platform.h"
#include <stdint.h>
#include <stdio.h>

// A conventional GL caller. The same code also runs against Mesa in the reference test.
void nclDrawDemo(float rotation) {
    glClearColor(0.04f, 0.08f, 0.12f, 1);
    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
    glMatrixMode(GL_PROJECTION);
    glLoadIdentity();
    glOrtho(-1, 1, -1, 1, -1, 1);
    glMatrixMode(GL_MODELVIEW);
    glLoadIdentity();
    glPushMatrix();
    glRotatef(rotation, 0, 0, 1);
    glEnable(GL_DEPTH_TEST);
    glDepthMask(GL_TRUE);
    glDepthFunc(GL_LESS);
    GLuint buffers[2], texture;
    glGenBuffers(2, buffers);
    glGenTextures(1, &texture);
    glBindTexture(GL_TEXTURE_2D, texture);
    const uint32_t pixels[] = {0xff0000ff, 0xff00ff00, 0xffff0000, 0xff00ffff};
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 2, 2, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
    glEnable(GL_TEXTURE_2D);
    const GLfloat verts[] = {-.75f, -.25f, .4f, 0, 0, .25f, -.25f, .4f, 1, 0, .25f, .75f, .4f, 1, 1,
        -.75f, .75f, .4f, 0, 1};
    const GLushort indices[] = {0, 1, 2, 0, 2, 3};
    glBindBuffer(GL_ARRAY_BUFFER, buffers[0]);
    glBufferData(GL_ARRAY_BUFFER, sizeof verts, NULL, GL_DYNAMIC_DRAW);
    glBufferSubData(GL_ARRAY_BUFFER, 0, sizeof verts, verts);
    glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, buffers[1]);
    glBufferData(GL_ELEMENT_ARRAY_BUFFER, sizeof indices, indices, GL_STATIC_DRAW);
    glEnableClientState(GL_VERTEX_ARRAY);
    glEnableClientState(GL_TEXTURE_COORD_ARRAY);
    glVertexPointer(3, GL_FLOAT, 20, NULL);
    glTexCoordPointer(2, GL_FLOAT, 20, (const void*)12);
    glColor4f(1, 1, 1, 1);
    glDrawElements(GL_TRIANGLES, 6, GL_UNSIGNED_SHORT, NULL);
    glDisableClientState(GL_TEXTURE_COORD_ARRAY);
    glDisable(GL_TEXTURE_2D);
    glColor4ub(180, 40, 210, 255);
    glTranslatef(.5f, -.5f, -.8f);
    glDrawArrays(GL_QUADS, 0, 4);
    glDisableClientState(GL_VERTEX_ARRAY);
    glPopMatrix();
    glDisable(GL_DEPTH_TEST);
    glEnable(GL_BLEND);
    glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
    glColor4f(1, 1, 1, .5f);
    glBegin(GL_QUADS);
    glVertex2f(-.12f, -.12f);
    glVertex2f(.12f, -.12f);
    glVertex2f(.12f, .12f);
    glVertex2f(-.12f, .12f);
    glEnd();
    glDisable(GL_BLEND);
    glDeleteTextures(1, &texture);
    glDeleteBuffers(2, buffers);
}
#ifndef NCL_REFERENCE
int nclGLDemo(uint32_t* page, uint32_t serial, float rotation) {
    nclGLReset();
    nclDrawDemo(rotation);
    return nclGLSubmit(page, serial);
}
#endif
