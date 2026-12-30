package dev.replay.render;

import org.lwjgl.opengl.GL20;

/**
 * A fragment shader for a {@link Pass}.
 *
 * <p>It is kept for good, as the renderer has room for few programs and never frees one.
 */
final class Program {
  private static final String VERTEX = "void main() { gl_Position = ftransform(); gl_TexCoord[0] = gl_MultiTexCoord0; }";

  private final String fragment;
  private boolean made;
  private int id;

  Program(String fragment) {
    this.fragment = fragment;
  }

  /**
   * Whether this renderer can use the program.
   */
  boolean ready() {
    if (made) return id != 0;
    made = true;
    try {
      id = make();
    } catch (RuntimeException | LinkageError e) {
      id = 0;
    }
    return id != 0;
  }

  private int make() {
    int program = GL20.glCreateProgram();
    int[] shaders = {GL20.glCreateShader(GL20.GL_VERTEX_SHADER), GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER)};
    for (int i = 0; i < 2; i++) {
      GL20.glShaderSource(shaders[i], i == 0 ? VERTEX : fragment);
      GL20.glCompileShader(shaders[i]);
      GL20.glAttachShader(program, shaders[i]);
    }
    GL20.glLinkProgram(program);
    boolean linked = GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) != 0;
    for (int shader : shaders) GL20.glDeleteShader(shader);
    if (linked) return program;
    GL20.glDeleteProgram(program);
    return 0;
  }

  /**
   * Use the program for what is drawn next.
   *
   * @param texture The name of the uniform for the bound texture.
   */
  void use(String texture) {
    GL20.glUseProgram(id);
    GL20.glUniform1i(GL20.glGetUniformLocation(id, texture), 0);
  }

  void set(String name, float value) {
    GL20.glUniform1f(GL20.glGetUniformLocation(id, name), value);
  }

  void set(String name, float x, float y, float z, float w) {
    GL20.glUniform4f(GL20.glGetUniformLocation(id, name), x, y, z, w);
  }

  static void none() {
    GL20.glUseProgram(0);
  }
}
