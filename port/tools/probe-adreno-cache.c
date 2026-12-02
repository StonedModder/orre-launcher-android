/* Read-only driver capability probe: private EGL context, no game or save files. */
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl31.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#ifndef GL_MAP_PERSISTENT_BIT_EXT
#define GL_MAP_PERSISTENT_BIT_EXT 0x0040
#define GL_MAP_COHERENT_BIT_EXT 0x0080
#endif

typedef void (*Storage)(GLenum, GLsizeiptr, const void*, GLbitfield);

static int has_extension(const char* name)
{
    GLint n = 0;
    glGetIntegerv(GL_NUM_EXTENSIONS, &n);
    for (GLint i = 0; i < n; ++i) {
        const char* extension = (const char*)glGetStringi(GL_EXTENSIONS, (GLuint)i);
        if (extension && !strcmp(extension, name)) return 1;
    }
    return 0;
}

static GLuint compute_program(void)
{
    const char* source = "#version 310 es\n"
        "layout(local_size_x=1) in;\n"
        "layout(std430,binding=0) readonly buffer In { uint val; };\n"
        "layout(std430,binding=1) writeonly buffer Out { uint result; };\n"
        "void main(){ result = val ^ 0x31e5704fu; }\n";
    GLuint s = glCreateShader(GL_COMPUTE_SHADER);
    glShaderSource(s, 1, &source, NULL);
    glCompileShader(s);
    GLint ok = 0;
    glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    if (!ok) { char log[512]; glGetShaderInfoLog(s, sizeof log, NULL, log); fprintf(stderr,"compile: %s\n",log); exit(4); }
    GLuint p = glCreateProgram();
    glProgramParameteri(p, GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL_TRUE);
    glAttachShader(p,s); glLinkProgram(p); glDeleteShader(s);
    glGetProgramiv(p, GL_LINK_STATUS, &ok);
    if (!ok) { char log[512]; glGetProgramInfoLog(p, sizeof log, NULL, log); fprintf(stderr,"link: %s\n",log); exit(4); }
    return p;
}

static void binary_roundtrip(GLuint p)
{
    GLint formats = 0, allocated = 0, linked = 0;
    GLsizei got = 0;
    GLenum type = 0;
    glGetIntegerv(GL_NUM_PROGRAM_BINARY_FORMATS, &formats);
    glGetProgramiv(p, GL_PROGRAM_BINARY_LENGTH, &allocated);
    if (formats <= 0 || allocated <= 0) { printf("program binary unavailable: formats=%d length=%d\n",formats,allocated); return; }
    void* data = malloc((size_t)allocated);
    if (!data) exit(4);
    glGetProgramBinary(p, allocated, &got, &type, data);
    GLuint cached = glCreateProgram();
    glProgramBinary(cached, type, data, got);
    glGetProgramiv(cached, GL_LINK_STATUS, &linked);
    printf("program binary: formats=%d bytes=%d format=0x%x reload_linked=%d error=0x%x\n", formats,got,type,linked,glGetError());
    glDeleteProgram(cached);
    free(data);
}

static int persistent_test(const char* name, GLuint p, GLsizeiptr bytes)
{
    Storage storage = (Storage)eglGetProcAddress(name);
    if (!storage) { printf("%s: no entry point\n", name); return 0; }
    const GLbitfield flags = GL_MAP_WRITE_BIT | GL_MAP_PERSISTENT_BIT_EXT | GL_MAP_COHERENT_BIT_EXT;
    GLuint b[2]; glGenBuffers(2,b);
    glBindBuffer(GL_SHADER_STORAGE_BUFFER,b[0]);
    storage(GL_SHADER_STORAGE_BUFFER,bytes,NULL,flags);
    GLenum error = glGetError();
    if (error != GL_NO_ERROR) {
        printf("%s: storage error=0x%x\n",name,error);
        glDeleteBuffers(2,b);
        return 0;
    }
    volatile uint32_t* mapped = glMapBufferRange(GL_SHADER_STORAGE_BUFFER,0,bytes,flags);
    error = glGetError();
    if (!mapped || error != GL_NO_ERROR) {
        printf("%s: map=%s error=0x%x\n",name,mapped?"non-null":"null",error);
        glDeleteBuffers(2,b);
        return 0;
    }
    glBindBufferBase(GL_SHADER_STORAGE_BUFFER,0,b[0]);
    glBindBuffer(GL_SHADER_STORAGE_BUFFER,b[1]);
    glBufferData(GL_SHADER_STORAGE_BUFFER,4,NULL,GL_STREAM_READ);
    glBindBufferBase(GL_SHADER_STORAGE_BUFFER,1,b[1]);
    glUseProgram(p);
    int pass = 0;
    const uint32_t words[] = {0x4f17b2d3u, 0x87cd912au, 0x73f36d58u};
    for (size_t i=0; i<sizeof words/sizeof words[0]; ++i) {
        *mapped = words[i];
        glDispatchCompute(1,1,1);
        glMemoryBarrier(GL_BUFFER_UPDATE_BARRIER_BIT);
        glFinish();
        const uint32_t* got = glMapBufferRange(GL_SHADER_STORAGE_BUFFER,0,4,GL_MAP_READ_BIT);
        if (got) {
            pass += (*got == (words[i] ^ 0x31e5704fu));
            glUnmapBuffer(GL_SHADER_STORAGE_BUFFER);
        }
    }
    error = glGetError();
    printf("%s: coherent map %lld bytes, GPU readback %d/3, error=0x%x\n",name,(long long)bytes,pass,error);
    glBindBuffer(GL_SHADER_STORAGE_BUFFER,b[0]);
    glUnmapBuffer(GL_SHADER_STORAGE_BUFFER);
    glDeleteBuffers(2,b);
    return pass==3 && error==GL_NO_ERROR;
}

int main(void)
{
    EGLDisplay d=eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if(d==EGL_NO_DISPLAY || !eglInitialize(d,NULL,NULL) || !eglBindAPI(EGL_OPENGL_ES_API)) {
        fprintf(stderr,"EGL display 0x%x\n",eglGetError()); return 2;
    }
    EGLConfig cfg; EGLint n=0;
    const EGLint conf[]={EGL_RENDERABLE_TYPE,EGL_OPENGL_ES3_BIT_KHR,EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_NONE};
    const EGLint surf[]={EGL_WIDTH,1,EGL_HEIGHT,1,EGL_NONE};
    const EGLint ctx[]={EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE};
    if(!eglChooseConfig(d,conf,&cfg,1,&n) || n!=1) { fprintf(stderr,"EGL config 0x%x\n",eglGetError()); return 2; }
    EGLSurface s=eglCreatePbufferSurface(d,cfg,surf);
    EGLContext x=eglCreateContext(d,cfg,EGL_NO_CONTEXT,ctx);
    if(s==EGL_NO_SURFACE || x==EGL_NO_CONTEXT || !eglMakeCurrent(d,s,s,x)) {
        fprintf(stderr,"EGL context 0x%x\n",eglGetError()); return 2;
    }
    printf("renderer: %s; version: %s\n",glGetString(GL_RENDERER),glGetString(GL_VERSION));
    printf("GL_EXT_buffer_storage advertised: %d\n",has_extension("GL_EXT_buffer_storage"));
    GLuint p=compute_program();
    binary_roundtrip(p);
    persistent_test("glBufferStorage",p,65536);
    if (has_extension("GL_EXT_buffer_storage")) persistent_test("glBufferStorageEXT",p,65536);
    glUseProgram(0); glDeleteProgram(p);
    eglMakeCurrent(d,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
    eglDestroyContext(d,x); eglDestroySurface(d,s); eglTerminate(d);
    return 0;
}
