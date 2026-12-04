package net.acousticarchitect.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;

/**
 * Render type for the translucent overlay faces: position + colour, translucent blending, no culling, depth test LEQUAL
 * and no depth write. The state shards are protected in {@link RenderStateShard}, so the type is built by extending
 * {@link RenderType} (the standard pattern) and applying the shards in its setup and teardown runnables.
 */
final class OverlayRenderTypes {
    /** Translucent, double-sided, depth-tested faces that do not write depth. */
    static final RenderType FACES = new Faces();

    private OverlayRenderTypes() {
    }

    private static final class Faces extends RenderType {
        private Faces() {
            super("acoustic_architect_overlay_faces", DefaultVertexFormat.POSITION_COLOR,
                    VertexFormat.Mode.QUADS, 1536, false, false, Faces::setup, Faces::teardown);
        }

        private static void setup() {
            RenderStateShard.POSITION_COLOR_SHADER.setupRenderState();
            RenderStateShard.TRANSLUCENT_TRANSPARENCY.setupRenderState();
            RenderStateShard.NO_CULL.setupRenderState();
            RenderStateShard.LEQUAL_DEPTH_TEST.setupRenderState();
            RenderStateShard.COLOR_WRITE.setupRenderState();
            RenderStateShard.NO_TEXTURE.setupRenderState();
        }

        private static void teardown() {
            RenderStateShard.NO_TEXTURE.clearRenderState();
            RenderStateShard.COLOR_WRITE.clearRenderState();
            RenderStateShard.LEQUAL_DEPTH_TEST.clearRenderState();
            RenderStateShard.NO_CULL.clearRenderState();
            RenderStateShard.TRANSLUCENT_TRANSPARENCY.clearRenderState();
            RenderStateShard.POSITION_COLOR_SHADER.clearRenderState();
        }
    }
}
