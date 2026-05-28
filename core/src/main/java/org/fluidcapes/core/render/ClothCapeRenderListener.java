package org.fluidcapes.core.render;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.labymod.api.Laby;
import net.labymod.api.client.entity.player.Player;
import net.labymod.api.client.entity.player.PlayerClothes;
import net.labymod.api.event.Phase;
import net.labymod.api.event.Subscribe;
import net.labymod.api.event.client.render.model.entity.player.PlayerCapeRenderEvent;
import net.labymod.api.event.client.render.model.entity.player.PlayerModelRenderEvent;
import org.fluidcapes.core.FluidCapesAddon;

public class ClothCapeRenderListener {

  private final FluidCapesAddon addon;
  private final ClothCapeRenderer renderer = new ClothCapeRenderer();
  private final Map<UUID, ClothCapeSimulation> simulations = new HashMap<>();

  public ClothCapeRenderListener(FluidCapesAddon addon) {
    this.addon = addon;
  }

  @Subscribe
  public void onCapeRender(PlayerCapeRenderEvent event) {
    if (event.phase() == Phase.PRE && this.shouldReplaceCape(event.player())) {
      event.setCancelled(true);
    }
  }

  @Subscribe
  public void onPlayerModelRender(PlayerModelRenderEvent event) {
    if (event.phase() != Phase.POST || event.type() != PlayerModelRenderEvent.Type.PLAYER || !this.shouldReplaceCape(event.player())) {
      return;
    }

    float partialTicks = Laby.labyAPI().minecraft().getPartialTicks();
    ClothCapeSimulation simulation = this.simulations.computeIfAbsent(event.player().getUniqueId(), id -> new ClothCapeSimulation());
    simulation.update(event.player(), partialTicks);
    this.renderer.render(event.stack(), simulation, event.getLightCoords());
    this.cleanupStaleSimulations();
  }

  private boolean shouldReplaceCape(Player player) {
    return this.addon.configuration().enabled().get()
        && !player.isInvisible()
        && !player.isWearingElytra()
        && player.isShownModelPart(PlayerClothes.CAPE)
        && player.getCloakTexture() != null;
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
      }
    }
  }
}
