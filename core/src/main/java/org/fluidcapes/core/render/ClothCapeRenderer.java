package org.fluidcapes.core.render;

import net.labymod.api.Laby;
import net.labymod.api.client.gfx.pipeline.renderer.mesh.MeshRenderer;
import net.labymod.api.client.gfx.shader.ShaderTextures;
import net.labymod.api.client.render.matrix.Stack;
import net.labymod.api.client.render.model.compiler.VertexCompiler;
import net.labymod.api.client.resources.ResourceLocation;
import net.labymod.api.laby3d.Laby3D;
import net.labymod.api.laby3d.pipeline.RenderStates;
import net.labymod.api.laby3d.vertex.VertexDescriptions;
import net.labymod.laby3d.api.buffers.BufferBuilder;
import net.labymod.laby3d.api.pipeline.DrawingMode;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class ClothCapeRenderer {

  private static final int OVERLAY_COORDS = 655360;
  private static final float RED = 1.0F;
  private static final float GREEN = 1.0F;
  private static final float BLUE = 1.0F;
  private static final float ALPHA = 1.0F;
  private static final float THICKNESS = 0.03F;

  void render(Stack stack, ClothCapeSimulation simulation, ResourceLocation texture, int lightCoords) {
    Laby3D laby3D = Laby.references().laby3D();
    BufferBuilder buffer = laby3D.begin(DrawingMode.QUADS, VertexDescriptions.MODEL);
    stack.push();
    stack.rotate(180.0F, 0.0F, 1.0F, 0.0F);
    stack.translate(0.0F, 0.0F, -0.125F);
    stack.rotate(-12.0F, 1.0F, 0.0F, 0.0F);
    Matrix4f pose = new Matrix4f(stack.getProvider().getPose());
    Matrix3f normalMatrix = new Matrix3f(stack.getProvider().getNormal());
    stack.pop();
    Vector3f[] vertexNormals = this.vertexNormals(simulation);

    for (int row = 0; row < ClothCapeSimulation.ROWS - 1; row++) {
      for (int column = 0; column < ClothCapeSimulation.COLUMNS - 1; column++) {
        ClothParticle topLeft = simulation.particle(column, row);
        ClothParticle topRight = simulation.particle(column + 1, row);
        ClothParticle bottomRight = simulation.particle(column + 1, row + 1);
        ClothParticle bottomLeft = simulation.particle(column, row + 1);
        Vector3f normal = this.normal(topLeft, bottomLeft, bottomRight);
        this.emit(buffer, pose, normalMatrix, topLeft, this.normalAt(vertexNormals, column, row), this.backU(column), this.faceV(row), normal, 1.0F, lightCoords);
        this.emit(buffer, pose, normalMatrix, bottomLeft, this.normalAt(vertexNormals, column, row + 1), this.backU(column), this.faceV(row + 1), normal, 1.0F, lightCoords);
        this.emit(
            buffer, pose, normalMatrix, bottomRight, this.normalAt(vertexNormals, column + 1, row + 1), this.backU(column + 1), this.faceV(row + 1), normal, 1.0F, lightCoords);
        this.emit(buffer, pose, normalMatrix, topRight, this.normalAt(vertexNormals, column + 1, row), this.backU(column + 1), this.faceV(row), normal, 1.0F, lightCoords);

        Vector3f backNormal = new Vector3f(normal).negate();
        this.emit(buffer, pose, normalMatrix, topRight, this.normalAt(vertexNormals, column + 1, row), this.frontU(column + 1), this.faceV(row), backNormal, -1.0F, lightCoords);
        this.emit(
            buffer, pose, normalMatrix, bottomRight, this.normalAt(vertexNormals, column + 1, row + 1), this.frontU(column + 1), this.faceV(row + 1), backNormal, -1.0F, lightCoords);
        this.emit(buffer, pose, normalMatrix, bottomLeft, this.normalAt(vertexNormals, column, row + 1), this.frontU(column), this.faceV(row + 1), backNormal, -1.0F, lightCoords);
        this.emit(buffer, pose, normalMatrix, topLeft, this.normalAt(vertexNormals, column, row), this.frontU(column), this.faceV(row), backNormal, -1.0F, lightCoords);
      }
    }

    this.emitEdges(buffer, pose, normalMatrix, simulation, vertexNormals, lightCoords);
    ShaderTextures.setShaderTexture(0, texture);
    laby3D.setupOverlayAndLightingTextures();
    MeshRenderer.drawImmediate(buffer.build(), RenderStates.TRANSLUCENT_EMOTES);
  }

  private void emit(
      BufferBuilder buffer,
      Matrix4f pose,
      Matrix3f normalMatrix,
      ClothParticle particle,
      Vector3f vertexNormal,
      float u,
      float v,
      Vector3f normal,
      float shellSide,
      int lightCoords
  ) {
    float offset = THICKNESS * 0.5F * shellSide;
    Vector3f position = new Vector3f(
        particle.x + vertexNormal.x * offset,
        -particle.y - vertexNormal.y * offset,
        particle.z + vertexNormal.z * offset);
    Vector3f transformedPosition = new Vector3f();
    Vector3f transformedNormal = new Vector3f(normal.x, -normal.y, normal.z);
    pose.transformPosition(position, transformedPosition);
    normalMatrix.transform(transformedNormal).normalize();
    VertexCompiler.DEFAULT
        .compile(
            buffer,
            transformedPosition.x,
            transformedPosition.y,
            transformedPosition.z,
            RED,
            GREEN,
            BLUE,
            ALPHA,
            u,
            v,
            OVERLAY_COORDS,
            lightCoords,
            transformedNormal.x,
            transformedNormal.y,
            transformedNormal.z);
  }

  private void emitEdges(
      BufferBuilder buffer,
      Matrix4f pose,
      Matrix3f normalMatrix,
      ClothCapeSimulation simulation,
      Vector3f[] vertexNormals,
      int lightCoords
  ) {
    for (int row = 0; row < ClothCapeSimulation.ROWS - 1; row++) {
      float leftU = 0.5F / 64.0F;
      this.emitEdge(buffer, pose, normalMatrix, simulation, vertexNormals, 0, row + 1, 0, row, leftU, this.faceV(row + 1), leftU, this.faceV(row), lightCoords);
      float rightU = 11.5F / 64.0F;
      this.emitEdge(
          buffer,
          pose,
          normalMatrix,
          simulation,
          vertexNormals,
          ClothCapeSimulation.COLUMNS - 1,
          row,
          ClothCapeSimulation.COLUMNS - 1,
          row + 1,
          rightU,
          this.faceV(row),
          rightU,
          this.faceV(row + 1),
          lightCoords);
    }

    float edgeV = 0.5F / 32.0F;
    for (int column = 0; column < ClothCapeSimulation.COLUMNS - 1; column++) {
      this.emitEdge(
          buffer,
          pose,
          normalMatrix,
          simulation,
          vertexNormals,
          column,
          0,
          column + 1,
          0,
          this.topU(column),
          edgeV,
          this.topU(column + 1),
          edgeV,
          lightCoords);
      this.emitEdge(
          buffer,
          pose,
          normalMatrix,
          simulation,
          vertexNormals,
          column + 1,
          ClothCapeSimulation.ROWS - 1,
          column,
          ClothCapeSimulation.ROWS - 1,
          this.bottomU(column + 1),
          edgeV,
          this.bottomU(column),
          edgeV,
          lightCoords);
    }
  }

  private void emitEdge(
      BufferBuilder buffer,
      Matrix4f pose,
      Matrix3f normalMatrix,
      ClothCapeSimulation simulation,
      Vector3f[] vertexNormals,
      int columnA,
      int rowA,
      int columnB,
      int rowB,
      float uA,
      float vA,
      float uB,
      float vB,
      int lightCoords
  ) {
    ClothParticle a = simulation.particle(columnA, rowA);
    ClothParticle b = simulation.particle(columnB, rowB);
    Vector3f normalA = this.normalAt(vertexNormals, columnA, rowA);
    Vector3f normalB = this.normalAt(vertexNormals, columnB, rowB);
    Vector3f sideNormal = this.sideNormal(a, b, normalA);
    this.emit(buffer, pose, normalMatrix, a, normalA, uA, vA, sideNormal, 1.0F, lightCoords);
    this.emit(buffer, pose, normalMatrix, b, normalB, uB, vB, sideNormal, 1.0F, lightCoords);
    this.emit(buffer, pose, normalMatrix, b, normalB, uB, vB, sideNormal, -1.0F, lightCoords);
    this.emit(buffer, pose, normalMatrix, a, normalA, uA, vA, sideNormal, -1.0F, lightCoords);
  }

  private Vector3f[] vertexNormals(ClothCapeSimulation simulation) {
    Vector3f[] normals = new Vector3f[ClothCapeSimulation.COLUMNS * ClothCapeSimulation.ROWS];
    for (int i = 0; i < normals.length; i++) {
      normals[i] = new Vector3f();
    }

    for (int row = 0; row < ClothCapeSimulation.ROWS - 1; row++) {
      for (int column = 0; column < ClothCapeSimulation.COLUMNS - 1; column++) {
        Vector3f normal = this.normal(simulation.particle(column, row), simulation.particle(column, row + 1), simulation.particle(column + 1, row + 1));
        normals[this.index(column, row)].add(normal);
        normals[this.index(column, row + 1)].add(normal);
        normals[this.index(column + 1, row + 1)].add(normal);
        normals[this.index(column + 1, row)].add(normal);
      }
    }

    for (Vector3f normal : normals) {
      if (normal.lengthSquared() < 1.0E-5F) {
        normal.set(0.0F, 0.0F, 1.0F);
      } else {
        normal.normalize();
      }
    }

    return normals;
  }

  private Vector3f normalAt(Vector3f[] normals, int column, int row) {
    return normals[this.index(column, row)];
  }

  private Vector3f sideNormal(ClothParticle a, ClothParticle b, Vector3f shellNormal) {
    Vector3f edge = new Vector3f(b.x - a.x, b.y - a.y, b.z - a.z);
    Vector3f sideNormal = edge.cross(shellNormal, new Vector3f());
    if (sideNormal.lengthSquared() < 1.0E-5F) {
      return new Vector3f(shellNormal);
    }

    return sideNormal.normalize();
  }

  private Vector3f normal(ClothParticle a, ClothParticle b, ClothParticle c) {
    Vector3f ab = new Vector3f(b.x - a.x, b.y - a.y, b.z - a.z);
    Vector3f ac = new Vector3f(c.x - a.x, c.y - a.y, c.z - a.z);
    ab.cross(ac);
    if (ab.lengthSquared() < 1.0E-5F) {
      return new Vector3f(0.0F, 0.0F, 1.0F);
    }

    return ab.normalize();
  }

  private float frontU(int column) {
    return (1.0F + column / (float)(ClothCapeSimulation.COLUMNS - 1) * 10.0F) / 64.0F;
  }

  private float backU(int column) {
    return (12.0F + column / (float)(ClothCapeSimulation.COLUMNS - 1) * 10.0F) / 64.0F;
  }

  private float topU(int column) {
    return this.frontU(column);
  }

  private float bottomU(int column) {
    return (11.0F + column / (float)(ClothCapeSimulation.COLUMNS - 1) * 10.0F) / 64.0F;
  }

  private float faceV(int row) {
    return (1.0F + row / (float)(ClothCapeSimulation.ROWS - 1) * 16.0F) / 32.0F;
  }

  private int index(int column, int row) {
    return row * ClothCapeSimulation.COLUMNS + column;
  }
}
