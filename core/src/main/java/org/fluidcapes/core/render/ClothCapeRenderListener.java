package org.fluidcapes.core.render;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.labymod.api.Laby;
import net.labymod.api.client.entity.player.Player;
import net.labymod.api.client.entity.player.PlayerClothes;
import net.labymod.api.client.resources.ResourceLocation;
import net.labymod.api.event.Phase;
import net.labymod.api.event.Subscribe;
import net.labymod.api.event.client.render.model.entity.player.PlayerCapeRenderEvent;
import net.labymod.api.event.client.render.model.entity.player.PlayerModelRenderEvent;
import org.fluidcapes.core.FluidCapesAddon;

public class ClothCapeRenderListener {

  private final FluidCapesAddon addon;
  private final ClothCapeRenderer renderer = new ClothCapeRenderer();
  private final Map<UUID, ClothCapeSimulation> simulations = new HashMap<>();
  private final Map<UUID, Integer> lightCoords = new HashMap<>();

  public ClothCapeRenderListener(FluidCapesAddon addon) {
    this.addon = addon;
  }

  @Subscribe
  public void onCapeRender(PlayerCapeRenderEvent event) {
    if (event.phase() != Phase.PRE || !this.shouldReplaceCape(event.player())) {
      return;
    }

    float partialTicks = Laby.labyAPI().minecraft().getPartialTicks();
    UUID uniqueId = event.player().getUniqueId();
    ResourceLocation texture = this.textureFor(event.player());
    if (texture == null) {
      return;
    }

    ClothCapeSimulation simulation = this.simulations.computeIfAbsent(uniqueId, id -> new ClothCapeSimulation());
    simulation.update(event.player(), partialTicks);
    this.renderer.render(event.stack(), simulation, texture, this.lightCoords.getOrDefault(uniqueId, 15728880));
    event.setCancelled(true);
    this.cleanupStaleSimulations();
  }

  @Subscribe
  public void onPlayerModelRender(PlayerModelRenderEvent event) {
    if (event.type() != PlayerModelRenderEvent.Type.PLAYER) {
      return;
    }

    if (event.phase() == Phase.PRE) {
      this.lightCoords.put(event.player().getUniqueId(), event.getLightCoords());
    }
  }

  private boolean shouldReplaceCape(Player player) {
    return this.addon.configuration().enabled().get()
        && !player.isInvisible()
        && !player.isWearingElytra()
        && player.isShownModelPart(PlayerClothes.CAPE)
        && this.textureFor(player) != null;
  }

  private ResourceLocation textureFor(Player player) {
    ResourceLocation customTexture = this.customTexture();
    return customTexture == null ? player.getCloakTexture() : customTexture;
  }

  private ResourceLocation customTexture() {
    String value = this.addon.configuration().customTexture().get();
    if (value == null) {
      return null;
    }

    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      return null;
    }

    try {
      return ResourceLocation.parse(trimmed);
    } catch (RuntimeException exception) {
      return null;
    }
  }

  private void cleanupStaleSimulations() {
    if (this.simulations.size() < 32 || Laby.labyAPI().minecraft().clientWorld() == null) {
      return;
    }

    Iterator<UUID> iterator = this.simulations.keySet().iterator();
    while (iterator.hasNext()) {
      UUID uniqueId = iterator.next();
      if (Laby.labyAPI().minecraft().clientWorld().getPlayer(uniqueId).isEmpty()) {
        iterator.remove();
        this.lightCoords.remove(uniqueId);
      }
    }
  }
}
