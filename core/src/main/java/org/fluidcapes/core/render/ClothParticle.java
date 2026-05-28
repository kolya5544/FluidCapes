package org.fluidcapes.core.render;

final class ClothParticle {

  float x;
  float y;
  float z;
  float prevX;
  float prevY;
  float prevZ;
  boolean pinned;

  void set(float x, float y, float z) {
    this.x = x;
    this.y = y;
    this.z = z;
    this.prevX = x;
    this.prevY = y;
    this.prevZ = z;
  }
}
