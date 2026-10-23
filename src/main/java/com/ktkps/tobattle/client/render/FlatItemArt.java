package com.ktkps.tobattle.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import com.mojang.math.Axis;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;

/** Adapted legacy flat sprite art: no inventory depth offset can escape the card's Z band. */
public final class FlatItemArt {
    private static final RandomSource ITEM_RANDOM = RandomSource.create(42);
    private FlatItemArt() {}
   public static void render(GuiGraphics g, ItemStack stack, int cx, int cy, int size, float rotationDeg, boolean shadow) {
      if (stack != null && !stack.isEmpty()) {
         Minecraft mc = Minecraft.getInstance();
         BakedModel model = mc.getItemRenderer().getModel(stack, null, null, 0);
         if (model != null) {
            try(var state=GuiRenderScope.state(g);var guiPose1=GuiRenderScope.pose(g)){
            // Tinted GuiGraphics.blit disables blending after each sprite. Restore the caller's
            // blend state so the card's translucent overlay can still reveal the entire artwork.
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            if (rotationDeg != 0.0F) {
               g.pose().translate((float)cx, (float)cy, 0.0F);
               g.pose().mulPose(Axis.ZP.rotationDegrees(rotationDeg));
               g.pose().translate((float)(-cx), (float)(-cy), 0.0F);
            }

            if (shadow) drawItemSprites(g, mc, model, stack, cx + 2, cy + 3, size, 0.0F, 0.0F, 0.0F, 0.35F, false);
            drawItemSprites(g, mc, model, stack, cx, cy, size, 1.0F, 1.0F, 1.0F, 1.0F, true);
            }
         }
      }
   }
   private static void drawItemSprites(
      GuiGraphics g,
      Minecraft mc,
      BakedModel model,
      ItemStack stack,
      int cx,
      int cy,
      int size,
      float rMul,
      float gMul,
      float bMul,
      float alpha,
      boolean applyTint
   ) {
      int x = cx - size / 2;
      int y = cy - size / 2;
      Set<String> drawn = new HashSet<>();
      boolean drewAny = false;
      List<BakedQuad> quads = model.getQuads(null, null, ITEM_RANDOM);
      if (quads != null && !quads.isEmpty()) {
         for (BakedQuad q : quads) {
            TextureAtlasSprite sprite = q.getSprite();
            if (sprite != null) {
               ResourceLocation name = sprite.contents().name();
               int tintIndex = q.getTintIndex();
               String key = tintIndex + ":" + name;
               if (drawn.add(key)) {
                  float red = rMul;
                  float grn = gMul;
                  float blu = bMul;
                  if (applyTint && q.isTinted()) {
                     int color = mc.getItemColors().getColor(stack, tintIndex);
                     red = rMul * ((float)(color >> 16 & 0xFF) / 255.0F);
                     grn = gMul * ((float)(color >> 8 & 0xFF) / 255.0F);
                     blu = bMul * ((float)(color & 0xFF) / 255.0F);
                  }

                  g.blit(x, y, 0, size, size, sprite, red, grn, blu, alpha);
                  drewAny = true;
               }
            }
         }
      }

      if (!drewAny) {
         for (Direction dir : Direction.values()) {
            List<BakedQuad> dirQuads = model.getQuads(null, dir, ITEM_RANDOM);
            if (dirQuads != null && !dirQuads.isEmpty()) {
               for (BakedQuad qx : dirQuads) {
                  TextureAtlasSprite sprite = qx.getSprite();
                  if (sprite != null) {
                     ResourceLocation name = sprite.contents().name();
                     int tintIndex = qx.getTintIndex();
                     String key = tintIndex + ":" + name;
                     if (drawn.add(key)) {
                        float red = rMul;
                        float grn = gMul;
                        float blu = bMul;
                        if (applyTint && qx.isTinted()) {
                           int color = mc.getItemColors().getColor(stack, tintIndex);
                           red = rMul * ((float)(color >> 16 & 0xFF) / 255.0F);
                           grn = gMul * ((float)(color >> 8 & 0xFF) / 255.0F);
                           blu = bMul * ((float)(color & 0xFF) / 255.0F);
                        }

                        g.blit(x, y, 0, size, size, sprite, red, grn, blu, alpha);
                        drewAny = true;
                        break;
                     }
                  }
               }
            }

            if (drewAny) {
               break;
            }
         }
      }

      if (!drewAny) {
         TextureAtlasSprite particle = model.getParticleIcon();
         if (particle != null) {
            g.blit(x, y, 0, size, size, particle, rMul, gMul, bMul, alpha);
         }
      }
   }
}
