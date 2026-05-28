package org.fluidcapes.core.render;

import java.util.List;
import net.labymod.api.Laby;
import net.labymod.api.client.entity.player.Player;
import net.labymod.api.client.world.ClientWorld;
import net.labymod.api.util.math.AxisAlignedBoundingBox;
import net.labymod.api.util.math.MathHelper;
import net.labymod.api.util.math.position.Position;
import org.joml.Vector3f;

final class ClothCapeSimulation {

  static final int COLUMNS = 25;
  static final int ROWS = 49;

  private static final float WIDTH = 10.0F / 16.0F;
  private static final float LENGTH = 16.0F / 16.0F;
  private static final float TIME_STEP = 1.0F / 60.0F;
  private static final float DAMPING = 0.78F;
  private static final float GRAVITY = -0.26F;
  private static final float COLLISION_RADIUS = 0.035F;
  private static final int CONSTRAINT_ITERATIONS = 8;
  private static final float TELEPORT_DISTANCE_SQUARED = 16.0F;
  private static final float MAX_FRAME_DISPLACEMENT = 0.11F;
  private static final float MAX_REST_OFFSET = 1.05F;
  private static final float RUNAWAY_DISTANCE_SQUARED = 9.0F;
  private static final float SELF_COLLISION_DISTANCE = 0.045F;
  private static final int SELF_COLLISION_ROW_GAP = 5;
  private static final float BODY_COLLISION_MARGIN = 0.025F;

  private final ClothParticle[] particles = new ClothParticle[COLUMNS * ROWS];
  private double lastPlayerX;
  private double lastPlayerY;
  private double lastPlayerZ;
  private float previousYaw;
  private long lastUpdateMillis;
  private boolean initialized;

  ClothCapeSimulation() {
    for (int i = 0; i < this.particles.length; i++) {
      this.particles[i] = new ClothParticle();
    }
  }

  ClothParticle particle(int column, int row) {
    return this.particles[this.index(column, row)];
  }

  void update(Player player, float partialTicks) {
    Position position = player.position();
    double playerX = position.lerpX(player.previousPosition(), partialTicks);
    double playerY = position.lerpY(player.previousPosition(), partialTicks);
    double playerZ = position.lerpZ(player.previousPosition(), partialTicks);
    float yaw = MathHelper.rotLerp(player.getBodyRotationY(), player.getPreviousBodyRotationY(), partialTicks);

    if (this.needsReset(playerX, playerY, playerZ, yaw)) {
      this.reset(playerX, playerY, playerZ, yaw);
    }

    long now = Laby.labyAPI().minecraft().getRunningMillis();
    float elapsed = Math.min((now - this.lastUpdateMillis) / 1000.0F, 0.05F);
    this.lastUpdateMillis = now;
    if (elapsed <= 0.0F) {
      elapsed = TIME_STEP;
    }

    this.pinTopRow();
    int subSteps = Math.max(1, Math.min(3, MathHelper.ceil(elapsed / TIME_STEP)));
    float step = elapsed / subSteps;
    for (int i = 0; i < subSteps; i++) {
      this.integrate(playerX, playerY, playerZ, yaw, step);
      for (int iteration = 0; iteration < CONSTRAINT_ITERATIONS; iteration++) {
        this.satisfyConstraints();
      }

      this.stabilizeTailDirection();
      this.resolveSelfCollisions();
      this.resolvePlayerCollisions(player, partialTicks);
      this.resolveCollisions(playerX, playerY, playerZ, yaw);
      this.constrainToRestPose();
      this.pinTopRow();
    }

    this.lastPlayerX = playerX;
    this.lastPlayerY = playerY;
    this.lastPlayerZ = playerZ;
    this.previousYaw = yaw;
  }

  private boolean needsReset(double playerX, double playerY, double playerZ, float yaw) {
    if (!this.initialized) {
      return true;
    }

    double dx = playerX - this.lastPlayerX;
    double dy = playerY - this.lastPlayerY;
    double dz = playerZ - this.lastPlayerZ;
    if (dx * dx + dy * dy + dz * dz > TELEPORT_DISTANCE_SQUARED) {
      return true;
    }

    for (int row = 0; row < ROWS; row++) {
      for (int column = 0; column < COLUMNS; column++) {
        ClothParticle particle = this.particle(column, row);
        if (!Float.isFinite(particle.x) || !Float.isFinite(particle.y) || !Float.isFinite(particle.z)) {
          return true;
        }

        Vector3f rest = this.restPosition(column, row);
        float restDx = particle.x - rest.x;
        float restDy = particle.y - rest.y;
        float restDz = particle.z - rest.z;
        if (restDx * restDx + restDy * restDy + restDz * restDz > RUNAWAY_DISTANCE_SQUARED) {
          return true;
        }
      }
    }

    return Math.abs(MathHelper.wrapDegrees(yaw - this.previousYaw)) > 120.0F;
  }

  private void constrainToRestPose() {
    for (int row = 1; row < ROWS; row++) {
      for (int column = 0; column < COLUMNS; column++) {
        ClothParticle particle = this.particle(column, row);
        Vector3f rest = this.restPosition(column, row);
        float dx = particle.x - rest.x;
        float dy = particle.y - rest.y;
        float dz = particle.z - rest.z;
        float distanceSquared = dx * dx + dy * dy + dz * dz;
        if (distanceSquared <= MAX_REST_OFFSET * MAX_REST_OFFSET) {
          continue;
        }

        float scale = MAX_REST_OFFSET / (float)Math.sqrt(distanceSquared);
        particle.x = rest.x + dx * scale;
        particle.y = rest.y + dy * scale;
        particle.z = rest.z + dz * scale;
        particle.prevX = MathHelper.lerp(particle.prevX, particle.x, 0.35F);
        particle.prevY = MathHelper.lerp(particle.prevY, particle.y, 0.35F);
        particle.prevZ = MathHelper.lerp(particle.prevZ, particle.z, 0.35F);
      }
    }
  }

  private void reset(double playerX, double playerY, double playerZ, float yaw) {
    for (int row = 0; row < ROWS; row++) {
      for (int column = 0; column < COLUMNS; column++) {
        ClothParticle particle = this.particle(column, row);
        Vector3f anchor = this.restPosition(column, row);
        particle.set(anchor.x, anchor.y, anchor.z);
        particle.pinned = row == 0;
      }
    }

    this.lastPlayerX = playerX;
    this.lastPlayerY = playerY;
    this.lastPlayerZ = playerZ;
    this.previousYaw = yaw;
    this.lastUpdateMillis = Laby.labyAPI().minecraft().getRunningMillis();
    this.initialized = true;
  }

  private void pinTopRow() {
    for (int column = 0; column < COLUMNS; column++) {
      Vector3f rest = this.restPosition(column, 0);
      this.particle(column, 0).set(rest.x, rest.y, rest.z);
    }
  }

  private void integrate(double playerX, double playerY, double playerZ, float yaw, float step) {
    float motionX = (float)(playerX - this.lastPlayerX);
    float motionY = MathHelper.clamp((float)(playerY - this.lastPlayerY), -0.07F, 0.07F);
    float motionZ = (float)(playerZ - this.lastPlayerZ);
    float yawRadians = (float)Math.toRadians(yaw);
    float sin = MathHelper.sin(yawRadians);
    float cos = MathHelper.cos(yawRadians);
    float localSideMotion = motionX * cos + motionZ * sin;
    float localForwardMotion = motionX * sin - motionZ * cos;
    float yawMotion = MathHelper.wrapDegrees(yaw - this.previousYaw) / 180.0F;
    float stepScale = Math.min(step / TIME_STEP, 2.0F);
    float accelY = GRAVITY * step * step;

    for (int row = 0; row < ROWS; row++) {
      float rowProgress = row / (float)(ROWS - 1);
      float inertia = rowProgress * rowProgress;
      float accelX = (localSideMotion * 2.0F * inertia - yawMotion * 0.08F * rowProgress) * stepScale;
      float verticalStrength = motionY < 0.0F ? 0.72F : 0.24F;
      float verticalInertia = -motionY * verticalStrength * inertia * stepScale;
      float accelZ = localForwardMotion * 1.7F * inertia * stepScale;
      for (int column = 0; column < COLUMNS; column++) {
        ClothParticle particle = this.particle(column, row);
        if (particle.pinned) {
          continue;
        }

        Vector3f rest = this.restPosition(column, row);
        float velocityX = (particle.x - particle.prevX) * DAMPING;
        float velocityY = (particle.y - particle.prevY) * DAMPING;
        float velocityZ = (particle.z - particle.prevZ) * DAMPING;
        particle.prevX = particle.x;
        particle.prevY = particle.y;
        particle.prevZ = particle.z;
        particle.x += this.clampDisplacement(velocityX + accelX + (rest.x - particle.x) * 0.012F);
        particle.y += this.clampDisplacement(velocityY + accelY + verticalInertia + (rest.y - particle.y) * 0.006F);
        particle.z += this.clampDisplacement(velocityZ + accelZ + (rest.z - particle.z) * 0.018F);
      }
    }
  }

  private void resolveSelfCollisions() {
    float minimumDistanceSquared = SELF_COLLISION_DISTANCE * SELF_COLLISION_DISTANCE;
    for (int column = 0; column < COLUMNS; column++) {
      for (int rowA = 1; rowA < ROWS - SELF_COLLISION_ROW_GAP; rowA++) {
        ClothParticle a = this.particle(column, rowA);
        for (int rowB = rowA + SELF_COLLISION_ROW_GAP; rowB < ROWS; rowB++) {
          ClothParticle b = this.particle(column, rowB);
          float dx = b.x - a.x;
          float dy = b.y - a.y;
          float dz = b.z - a.z;
          float distanceSquared = dx * dx + dy * dy + dz * dz;
          if (distanceSquared >= minimumDistanceSquared) {
            continue;
          }

          float distance = (float)Math.sqrt(Math.max(distanceSquared, 1.0E-6F));
          if (distanceSquared < 1.0E-6F) {
            dz = rowA % 2 == 0 ? SELF_COLLISION_DISTANCE : -SELF_COLLISION_DISTANCE;
            dx = 0.0F;
            dy = 0.0F;
            distance = SELF_COLLISION_DISTANCE * 0.5F;
          }

          float push = (SELF_COLLISION_DISTANCE - distance) / distance * 0.5F;
          float pushX = dx * push;
          float pushY = dy * push;
          float pushZ = dz * push;
          if (!a.pinned) {
            a.x -= pushX;
            a.y -= pushY;
            a.z -= pushZ;
            a.prevX = MathHelper.lerp(a.prevX, a.x, 0.25F);
            a.prevY = MathHelper.lerp(a.prevY, a.y, 0.25F);
            a.prevZ = MathHelper.lerp(a.prevZ, a.z, 0.25F);
          }

          b.x += pushX;
          b.y += pushY;
          b.z += pushZ;
          b.prevX = MathHelper.lerp(b.prevX, b.x, 0.25F);
          b.prevY = MathHelper.lerp(b.prevY, b.y, 0.25F);
          b.prevZ = MathHelper.lerp(b.prevZ, b.z, 0.25F);
        }
      }
    }
  }

  private void stabilizeTailDirection() {
    int firstTailRow = Math.max(2, ROWS - 12);
    for (int row = firstTailRow; row < ROWS; row++) {
      float influence = (row - firstTailRow) / (float)(ROWS - firstTailRow - 1);
      for (int column = 0; column < COLUMNS; column++) {
        ClothParticle tail = this.particle(column, row);
        ClothParticle parent = this.particle(column, row - 1);
        ClothParticle grandParent = this.particle(column, row - 2);

        float expectedX = parent.x + (parent.x - grandParent.x);
        float expectedY = parent.y + (parent.y - grandParent.y);
        float expectedZ = parent.z + (parent.z - grandParent.z);
        float blend = 0.28F + influence * 0.34F;
        tail.x = MathHelper.lerp(tail.x, expectedX, blend);
        tail.y = MathHelper.lerp(tail.y, expectedY, blend * 0.75F);
        tail.z = MathHelper.lerp(tail.z, expectedZ, blend);
        tail.prevX = MathHelper.lerp(tail.prevX, tail.x, 0.16F);
        tail.prevY = MathHelper.lerp(tail.prevY, tail.y, 0.12F);
        tail.prevZ = MathHelper.lerp(tail.prevZ, tail.z, 0.16F);
      }
    }
  }

  private void resolvePlayerCollisions(Player player, float partialTicks) {
    BodyCollision[] collisions = this.playerCollisions(player, partialTicks);
    for (ClothParticle particle : this.particles) {
      if (particle.pinned) {
        continue;
      }

      Vector3f playerLocal = this.capeToPlayerLocal(particle.x, particle.y, particle.z);
      boolean changed = false;
      for (BodyCollision collision : collisions) {
        changed |= collision.projectOut(playerLocal);
      }

      if (changed) {
        Vector3f local = this.playerLocalToCape(playerLocal.x, playerLocal.y, playerLocal.z);
        particle.x = local.x;
        particle.y = local.y;
        particle.z = local.z;
        particle.prevX = MathHelper.lerp(particle.prevX, particle.x, 0.42F);
        particle.prevY = MathHelper.lerp(particle.prevY, particle.y, 0.42F);
        particle.prevZ = MathHelper.lerp(particle.prevZ, particle.z, 0.42F);
      }
    }
  }

  private BodyCollision[] playerCollisions(Player player, float partialTicks) {
    float walkSpeed = MathHelper.clamp(player.getWalkingSpeed(partialTicks), 0.0F, 1.0F);
    float walkPhase = player.getMovementFactor(partialTicks) * 0.6662F;
    float armSwing = MathHelper.cos(walkPhase) * 0.55F * walkSpeed;
    float legSwing = MathHelper.cos(walkPhase) * 0.65F * walkSpeed;
    float slimInset = player.isSlim() ? 0.03125F : 0.0F;

    return new BodyCollision[] {
        new BodyCollision(0.0F, 0.39F, 0.0F, 0.265F, 0.405F, 0.12F, 0.0F),
        new BodyCollision(-0.365F + slimInset, 0.39F, 0.0F, 0.115F - slimInset * 0.5F, 0.39F, 0.1F, -armSwing),
        new BodyCollision(0.365F - slimInset, 0.39F, 0.0F, 0.115F - slimInset * 0.5F, 0.39F, 0.1F, armSwing),
        new BodyCollision(-0.125F, 0.9F, 0.0F, 0.13F, 0.43F, 0.11F, legSwing),
        new BodyCollision(0.125F, 0.9F, 0.0F, 0.13F, 0.43F, 0.11F, -legSwing)
    };
  }

  private static final class BodyCollision {
    private final float centerX;
    private final float centerY;
    private final float centerZ;
    private final float halfX;
    private final float halfY;
    private final float halfZ;
    private final float rotationX;

    private BodyCollision(float centerX, float centerY, float centerZ, float halfX, float halfY, float halfZ, float rotationX) {
      this.centerX = centerX;
      this.centerY = centerY;
      this.centerZ = centerZ;
      this.halfX = halfX + BODY_COLLISION_MARGIN;
      this.halfY = halfY + BODY_COLLISION_MARGIN;
      this.halfZ = halfZ + BODY_COLLISION_MARGIN;
      this.rotationX = rotationX;
    }

    private boolean projectOut(Vector3f point) {
      float localX = point.x - this.centerX;
      float localY = point.y - this.centerY;
      float localZ = point.z - this.centerZ;
      float sin = MathHelper.sin(-this.rotationX);
      float cos = MathHelper.cos(-this.rotationX);
      float boxY = localY * cos - localZ * sin;
      float boxZ = localY * sin + localZ * cos;

      if (localX < -this.halfX || localX > this.halfX || boxY < -this.halfY || boxY > this.halfY || boxZ < -this.halfZ || boxZ > this.halfZ) {
        return false;
      }

      boxZ = this.halfZ;

      sin = MathHelper.sin(this.rotationX);
      cos = MathHelper.cos(this.rotationX);
      point.x = this.centerX + localX;
      point.y = this.centerY + boxY * cos - boxZ * sin;
      point.z = this.centerZ + boxY * sin + boxZ * cos;
      return true;
    }
  }

  private void satisfyConstraints() {
    float horizontal = WIDTH / (COLUMNS - 1);
    float vertical = LENGTH / (ROWS - 1);
    float diagonal = (float)Math.sqrt(horizontal * horizontal + vertical * vertical);

    for (int row = 0; row < ROWS; row++) {
      for (int column = 0; column < COLUMNS; column++) {
        if (column + 1 < COLUMNS) {
          this.satisfy(this.particle(column, row), this.particle(column + 1, row), horizontal, 1.0F);
        }

        if (row + 1 < ROWS) {
          this.satisfy(this.particle(column, row), this.particle(column, row + 1), vertical, 1.0F);
        }

        if (column + 1 < COLUMNS && row + 1 < ROWS) {
          this.satisfy(this.particle(column, row), this.particle(column + 1, row + 1), diagonal, 0.55F);
          this.satisfy(this.particle(column + 1, row), this.particle(column, row + 1), diagonal, 0.55F);
        }

        if (column + 2 < COLUMNS) {
          this.satisfy(this.particle(column, row), this.particle(column + 2, row), horizontal * 2.0F, 0.18F);
        }

        if (row + 2 < ROWS) {
          this.satisfy(this.particle(column, row), this.particle(column, row + 2), vertical * 2.0F, 0.2F);
        }
      }
    }
  }

  private void satisfy(ClothParticle a, ClothParticle b, float restLength, float stiffness) {
    float dx = b.x - a.x;
    float dy = b.y - a.y;
    float dz = b.z - a.z;
    float distance = (float)Math.sqrt(dx * dx + dy * dy + dz * dz);
    if (distance < 1.0E-5F) {
      return;
    }

    float correction = (distance - restLength) / distance * stiffness;
    float correctionX = dx * correction;
    float correctionY = dy * correction;
    float correctionZ = dz * correction;
    if (a.pinned && b.pinned) {
      return;
    }

    if (a.pinned) {
      b.x -= correctionX;
      b.y -= correctionY;
      b.z -= correctionZ;
    } else if (b.pinned) {
      a.x += correctionX;
      a.y += correctionY;
      a.z += correctionZ;
    } else {
      a.x += correctionX * 0.5F;
      a.y += correctionY * 0.5F;
      a.z += correctionZ * 0.5F;
      b.x -= correctionX * 0.5F;
      b.y -= correctionY * 0.5F;
      b.z -= correctionZ * 0.5F;
    }
  }

  private void resolveCollisions(double playerX, double playerY, double playerZ, float yaw) {
    ClientWorld world = Laby.labyAPI().minecraft().clientWorld();
    if (world == null) {
      return;
    }

    AxisAlignedBoundingBox clothBounds = this.worldBounds(playerX, playerY, playerZ, yaw).inflate(0.2);
    List<AxisAlignedBoundingBox> blockCollisions = world.getBlockCollisions(clothBounds);

    for (ClothParticle particle : this.particles) {
      if (particle.pinned) {
        continue;
      }

      Vector3f worldPosition = this.localToWorld(particle.x, particle.y, particle.z, playerX, playerY, playerZ, yaw);
      boolean changed = false;
      for (AxisAlignedBoundingBox collision : blockCollisions) {
        changed |= this.projectOut(worldPosition, collision);
      }

      if (changed) {
        Vector3f local = this.worldToLocal(worldPosition.x, worldPosition.y, worldPosition.z, playerX, playerY, playerZ, yaw);
        particle.x = local.x;
        particle.y = local.y;
        particle.z = local.z;
        particle.prevX = MathHelper.lerp(particle.prevX, particle.x, 0.45F);
        particle.prevY = MathHelper.lerp(particle.prevY, particle.y, 0.45F);
        particle.prevZ = MathHelper.lerp(particle.prevZ, particle.z, 0.45F);
      }
    }
  }

  private AxisAlignedBoundingBox worldBounds(double playerX, double playerY, double playerZ, float yaw) {
    double minX = Double.POSITIVE_INFINITY;
    double minY = Double.POSITIVE_INFINITY;
    double minZ = Double.POSITIVE_INFINITY;
    double maxX = Double.NEGATIVE_INFINITY;
    double maxY = Double.NEGATIVE_INFINITY;
    double maxZ = Double.NEGATIVE_INFINITY;

    for (ClothParticle particle : this.particles) {
      Vector3f worldPosition = this.localToWorld(particle.x, particle.y, particle.z, playerX, playerY, playerZ, yaw);
      minX = Math.min(minX, worldPosition.x);
      minY = Math.min(minY, worldPosition.y);
      minZ = Math.min(minZ, worldPosition.z);
      maxX = Math.max(maxX, worldPosition.x);
      maxY = Math.max(maxY, worldPosition.y);
      maxZ = Math.max(maxZ, worldPosition.z);
    }

    return new AxisAlignedBoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
  }

  private boolean projectOut(Vector3f point, AxisAlignedBoundingBox box) {
    AxisAlignedBoundingBox inflated = box.inflate(COLLISION_RADIUS);
    if (!inflated.intersects(point.x, point.y, point.z, point.x, point.y, point.z)) {
      return false;
    }

    double pushMinX = Math.abs(point.x - inflated.getMinX());
    double pushMaxX = Math.abs(inflated.getMaxX() - point.x);
    double pushMinY = Math.abs(point.y - inflated.getMinY());
    double pushMaxY = Math.abs(inflated.getMaxY() - point.y);
    double pushMinZ = Math.abs(point.z - inflated.getMinZ());
    double pushMaxZ = Math.abs(inflated.getMaxZ() - point.z);
    double minPush = Math.min(Math.min(Math.min(pushMinX, pushMaxX), Math.min(pushMinY, pushMaxY)), Math.min(pushMinZ, pushMaxZ));

    if (minPush == pushMinX) {
      point.x = (float)inflated.getMinX();
    } else if (minPush == pushMaxX) {
      point.x = (float)inflated.getMaxX();
    } else if (minPush == pushMinY) {
      point.y = (float)inflated.getMinY();
    } else if (minPush == pushMaxY) {
      point.y = (float)inflated.getMaxY();
    } else if (minPush == pushMinZ) {
      point.z = (float)inflated.getMinZ();
    } else {
      point.z = (float)inflated.getMaxZ();
    }

    return true;
  }

  private Vector3f restPosition(int column, int row) {
    float horizontal = WIDTH / (COLUMNS - 1);
    float vertical = LENGTH / (ROWS - 1);
    float x = -WIDTH * 0.5F + horizontal * column;
    float y = -vertical * row;
    float z = 0.03F;
    return new Vector3f(x, y, z);
  }

  private Vector3f localToWorld(float x, float y, float z, double playerX, double playerY, double playerZ, float yaw) {
    Vector3f playerLocal = this.capeToPlayerLocal(x, y, z);
    float yawRadians = (float)Math.toRadians(yaw);
    float sin = MathHelper.sin(yawRadians);
    float cos = MathHelper.cos(yawRadians);
    return new Vector3f(
        (float)(playerX + playerLocal.x * cos - playerLocal.z * sin),
        (float)(playerY + playerLocal.y),
        (float)(playerZ + playerLocal.x * sin + playerLocal.z * cos));
  }

  private Vector3f worldToLocal(float x, float y, float z, double playerX, double playerY, double playerZ, float yaw) {
    float dx = (float)(x - playerX);
    float dz = (float)(z - playerZ);
    float yawRadians = (float)Math.toRadians(yaw);
    float sin = MathHelper.sin(yawRadians);
    float cos = MathHelper.cos(yawRadians);
    return this.playerLocalToCape(dx * cos + dz * sin, (float)(y - playerY), -dx * sin + dz * cos);
  }

  private Vector3f capeToPlayerLocal(float x, float y, float z) {
    float renderY = -y;
    float radians = (float)Math.toRadians(-12.0F);
    float sin = MathHelper.sin(radians);
    float cos = MathHelper.cos(radians);
    float rotatedY = renderY * cos - z * sin;
    float rotatedZ = renderY * sin + z * cos - 0.125F;
    return new Vector3f(-x, rotatedY, -rotatedZ);
  }

  private Vector3f playerLocalToCape(float x, float y, float z) {
    float unrotatedX = -x;
    float unrotatedZ = -z + 0.125F;
    float radians = (float)Math.toRadians(12.0F);
    float sin = MathHelper.sin(radians);
    float cos = MathHelper.cos(radians);
    float capeY = y * cos - unrotatedZ * sin;
    float capeZ = y * sin + unrotatedZ * cos;
    return new Vector3f(unrotatedX, -capeY, capeZ);
  }

  private float clampDisplacement(float value) {
    return MathHelper.clamp(value, -MAX_FRAME_DISPLACEMENT, MAX_FRAME_DISPLACEMENT);
  }

  private int index(int column, int row) {
    return row * COLUMNS + column;
  }
}
