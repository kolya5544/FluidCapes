package org.fluidcapes.core;

import net.labymod.api.addon.LabyAddon;
import net.labymod.api.models.addon.annotation.AddonMain;
import org.fluidcapes.core.render.ClothCapeRenderListener;

@AddonMain
public class FluidCapesAddon extends LabyAddon<FluidCapesConfiguration> {

  @Override
  protected void enable() {
    this.registerSettingCategory();
    this.registerListener(new ClothCapeRenderListener(this));
    this.logger().info("Enabled FluidCapes");
  }

  @Override
  protected Class<FluidCapesConfiguration> configurationClass() {
    return FluidCapesConfiguration.class;
  }
}
