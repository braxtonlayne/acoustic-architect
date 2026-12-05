package net.acousticarchitect.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.UUID;
import java.util.function.Consumer;
import net.acousticarchitect.client.ClientSelection;
import net.acousticarchitect.client.ClientZoneCache;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.zone.AcousticZone;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;

/**
 * Draws the acoustic zones around the player while a Tuning Baton or Acoustic Reel is held in either hand.
 *
 * <p>Rendering happens at {@link RenderLevelStageEvent.Stage#AFTER_TRANSLUCENT_BLOCKS}: after the opaque and
 * translucent world (so the overlay blends over glass and is depth-tested against everything already drawn) and before
 * particles, the hand and the GUI. Drawing before particles would also work, but it would not be blended over
 * translucent blocks that come later in the frame.
 *
 * <p>Per frame: zones within {@link #ZONE_RANGE} blocks come from {@link ZoneMeshCache} (rebuilt only on change), are
 * culled against the frustum with their cached bounds, and are emitted into the shared buffers. The selected zone's
 * wireframe is flushed separately at a wider line width. Block bindings are labelled within {@link #LABEL_RANGE}
 * blocks, reading the chunks around the camera with one reusable consumer.
 */
@Mod.EventBusSubscriber(modid = "acoustic_architect", value = Dist.CLIENT)
public final class ZoneOverlayRenderer {
    static final double ZONE_RANGE = 64.0;
    static final double LABEL_RANGE = 24.0;
    private static final double LABEL_RANGE_SQ = LABEL_RANGE * LABEL_RANGE;
    private static final int LABEL_CHUNK_RADIUS = 2;
    private static final float LABEL_SCALE = 0.025F;
    private static final float SELECTED_LINE_WIDTH = 3.0F;
    private static final int PREVIEW_GREEN = 0x40FF70;

    private static final ResourceLocation TUNING_BATON = CoreCodec.parseId("acoustic_architect:tuning_baton");
    private static final ResourceLocation ACOUSTIC_REEL = CoreCodec.parseId("acoustic_architect:acoustic_reel");

    private static final ZoneMeshCache MESHES = new ZoneMeshCache();
    private static final ObjectArrayList<AcousticZone> NEAR = new ObjectArrayList<>();
    private static final OverlayVertices PREVIEW_LINES = new OverlayVertices();
    private static final OverlayVertices PREVIEW_FACES = new OverlayVertices();
    private static final LabelPass LABELS = new LabelPass();
    /** The selected zone's route (white, so it reads against every zone colour) and the zone it was built for. */
    private static final OverlayVertices ROUTE_LINES = new OverlayVertices();
    private static final int ROUTE_ARGB = 0xE6FFFFFF;
    @javax.annotation.Nullable
    private static AcousticZone routeOf;
    private static long lastRevision = Long.MIN_VALUE;

    private ZoneOverlayRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || !holdsOverlayTool(player)) {
            return;
        }
        render(event, mc, level);
    }

    private static boolean holdsOverlayTool(LocalPlayer player) {
        return isOverlayTool(player.getMainHandItem()) || isOverlayTool(player.getOffhandItem());
    }

    private static boolean isOverlayTool(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && (id.equals(TUNING_BATON) || id.equals(ACOUSTIC_REEL));
    }

    private static void render(RenderLevelStageEvent event, Minecraft mc, ClientLevel level) {
        Vec3 cam = event.getCamera().getPosition();
        double camX = cam.x;
        double camY = cam.y;
        double camZ = cam.z;
        float partial = event.getPartialTick();

        ClientZoneCache cache = ClientZoneCache.get();
        long revision = cache.revision();
        if (revision != lastRevision) {
            MESHES.prune(cache.zones());
            lastRevision = revision;
        }

        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        // Neither render type has a buffer of its own in the game's buffer source, so asking for one ends the other's
        // batch: all faces are written and drawn before the line buffer is fetched.
        VertexConsumer faceBuffer = buffers.getBuffer(OverlayRenderTypes.FACES);

        cache.zones().collectNear(camX, camY, camZ, ZONE_RANGE, NEAR);
        Frustum frustum = event.getFrustum();
        UUID selectedId = ClientSelection.selectedZone();
        AcousticZone selectedZone = null;
        ZoneMesh selectedMesh = null;

        Matrix4f view = pose.last().pose();
        for (int i = 0; i < NEAR.size(); i++) {
            AcousticZone zone = NEAR.get(i);
            ZoneMesh mesh = MESHES.meshFor(zone);
            if (!frustum.isVisible(mesh.bounds())) {
                continue;
            }
            float fx = (float) (mesh.originX() - camX);
            float fy = (float) (mesh.originY() - camY);
            float fz = (float) (mesh.originZ() - camZ);
            boolean selected = zone.id().equals(selectedId);
            int rgb = OverlayStyle.colourFor(zone, selected);
            emitFaces(faceBuffer, view, fx, fy, fz, mesh.faces(), OverlayStyle.faceArgb(rgb));
            if (selected) {
                selectedZone = zone;
                selectedMesh = mesh;
            }
        }
        float time = level.getGameTime() + partial;
        drawPreview(view, faceBuffer, true, camX, camY, camZ, time);
        buffers.endBatch(OverlayRenderTypes.FACES);

        VertexConsumer lineBuffer = buffers.getBuffer(RenderType.lines());
        for (int i = 0; i < NEAR.size(); i++) {
            AcousticZone zone = NEAR.get(i);
            ZoneMesh mesh = MESHES.meshFor(zone);
            if (mesh == selectedMesh || !frustum.isVisible(mesh.bounds())) {
                continue;
            }
            emitLines(lineBuffer, view, (float) (mesh.originX() - camX), (float) (mesh.originY() - camY),
                    (float) (mesh.originZ() - camZ), mesh.lines(),
                    OverlayStyle.lineArgb(OverlayStyle.colourFor(zone, false)));
        }
        drawPreview(view, lineBuffer, false, camX, camY, camZ, time);
        buffers.endBatch(RenderType.lines());

        if (selectedMesh != null) {
            float fx = (float) (selectedMesh.originX() - camX);
            float fy = (float) (selectedMesh.originY() - camY);
            float fz = (float) (selectedMesh.originZ() - camZ);
            int rgb = OverlayStyle.colourFor(selectedZone, true);
            VertexConsumer thick = buffers.getBuffer(RenderType.lines());
            emitLines(thick, view, fx, fy, fz, selectedMesh.lines(), OverlayStyle.lineArgb(rgb));
            if (!selectedZone.motion().isStationary()) {
                // The selected zone's route, from its anchor (the shape's minimum corner). The vertices are rebuilt
                // only when another zone object is selected (an edited zone is a new object).
                if (routeOf != selectedZone) {
                    routeOf = selectedZone;
                    ROUTE_LINES.clear();
                    OverlayGeometry.route(ROUTE_LINES, selectedZone.motion());
                }
                emitLines(thick, view, (float) (selectedZone.shape().minX() - camX),
                        (float) (selectedZone.shape().minY() - camY), (float) (selectedZone.shape().minZ() - camZ),
                        ROUTE_LINES, ROUTE_ARGB);
            }
            RenderSystem.lineWidth(SELECTED_LINE_WIDTH);
            buffers.endBatch(RenderType.lines());
            RenderSystem.lineWidth(1.0F);
        }

        LABELS.begin(pose, event.getCamera(), camX, camY, camZ, buffers, mc.font);
        int chunkX = Mth.floor(camX) >> 4;
        int chunkZ = Mth.floor(camZ) >> 4;
        for (int dx = -LABEL_CHUNK_RADIUS; dx <= LABEL_CHUNK_RADIUS; dx++) {
            for (int dz = -LABEL_CHUNK_RADIUS; dz <= LABEL_CHUNK_RADIUS; dz++) {
                cache.bindings().forEachInChunk(ChunkPos.asLong(chunkX + dx, chunkZ + dz), LABELS);
            }
        }
        LABELS.end();

        buffers.endBatch();
    }

    /** Writes the Baton selection's pulsing box into {@code buffer}: its faces, or else its edges. */
    private static void drawPreview(Matrix4f view, VertexConsumer buffer, boolean faces,
                                    double camX, double camY, double camZ, float time) {
        BlockPos a = ClientSelection.posA();
        BlockPos b = ClientSelection.posB();
        if (a == null && b == null) {
            return;
        }
        BlockPos p = a != null ? a : b;
        BlockPos q = b != null ? b : a;
        int x0 = Math.min(p.getX(), q.getX());
        int y0 = Math.min(p.getY(), q.getY());
        int z0 = Math.min(p.getZ(), q.getZ());
        int x1 = Math.max(p.getX(), q.getX()) + 1;
        int y1 = Math.max(p.getY(), q.getY()) + 1;
        int z1 = Math.max(p.getZ(), q.getZ()) + 1;

        float pulse = 0.5F + 0.5F * Mth.sin(time * 0.2F);
        float fx = (float) (x0 - camX);
        float fy = (float) (y0 - camY);
        float fz = (float) (z0 - camZ);
        if (faces) {
            int faceAlpha = Mth.clamp((int) ((0.10F + 0.10F * pulse) * 255F), 0, 255);
            PREVIEW_FACES.clear();
            OverlayGeometry.boxFaces(PREVIEW_FACES, 0F, 0F, 0F, x1 - x0, y1 - y0, z1 - z0);
            emitFaces(buffer, view, fx, fy, fz, PREVIEW_FACES, (faceAlpha << 24) | PREVIEW_GREEN);
        } else {
            int lineAlpha = Mth.clamp((int) ((0.55F + 0.35F * pulse) * 255F), 0, 255);
            PREVIEW_LINES.clear();
            OverlayGeometry.boxEdges(PREVIEW_LINES, 0F, 0F, 0F, x1 - x0, y1 - y0, z1 - z0);
            emitLines(buffer, view, fx, fy, fz, PREVIEW_LINES, (lineAlpha << 24) | PREVIEW_GREEN);
        }
    }

    private static void emitLines(VertexConsumer vc, Matrix4f view, float fx, float fy, float fz,
                                  OverlayVertices vertices, int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        int a = (argb >>> 24) & 0xFF;
        for (int i = 0; i < vertices.vertexCount(); i++) {
            vc.vertex(view, fx + vertices.x(i), fy + vertices.y(i), fz + vertices.z(i))
                    .color(r, g, b, a)
                    .normal(0F, 1F, 0F)
                    .endVertex();
        }
    }

    private static void emitFaces(VertexConsumer vc, Matrix4f view, float fx, float fy, float fz,
                                  OverlayVertices vertices, int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        int a = (argb >>> 24) & 0xFF;
        for (int i = 0; i < vertices.vertexCount(); i++) {
            vc.vertex(view, fx + vertices.x(i), fy + vertices.y(i), fz + vertices.z(i))
                    .color(r, g, b, a)
                    .endVertex();
        }
    }

    /**
     * Billboarded icon and cue label above each block binding in range. One instance is reused for every binding, so
     * the chunk iteration passes it as the consumer without allocating.
     */
    private static final class LabelPass implements Consumer<AcousticBinding> {
        private PoseStack pose;
        private Camera camera;
        private double camX;
        private double camY;
        private double camZ;
        private MultiBufferSource.BufferSource buffers;
        private Font font;

        void begin(PoseStack pose, Camera camera, double camX, double camY, double camZ,
                   MultiBufferSource.BufferSource buffers, Font font) {
            this.pose = pose;
            this.camera = camera;
            this.camX = camX;
            this.camY = camY;
            this.camZ = camZ;
            this.buffers = buffers;
            this.font = font;
        }

        void end() {
            pose = null;
            camera = null;
            buffers = null;
            font = null;
        }

        @Override
        public void accept(AcousticBinding binding) {
            if (!(binding.target() instanceof BindingTarget.Block block)) {
                return;
            }
            double dx = block.x() + 0.5 - camX;
            double dy = block.y() + 1.25 - camY;
            double dz = block.z() + 0.5 - camZ;
            if (dx * dx + dy * dy + dz * dz > LABEL_RANGE_SQ) {
                return;
            }
            String name = labelText(binding);
            float half = font.width(name) * 0.5F;
            int iconArgb = OverlayStyle.iconArgb(OverlayStyle.colourForBinding(binding));

            pose.pushPose();
            pose.translate(dx, dy, dz);
            pose.mulPose(camera.rotation());
            pose.scale(-LABEL_SCALE, -LABEL_SCALE, LABEL_SCALE);
            Matrix4f m = pose.last().pose();
            drawIcon(buffers.getBuffer(OverlayRenderTypes.FACES), m, -half - 11F, -1F, -half - 3F, 8F, iconArgb);
            font.drawInBatch(name, -half, 0F, 0xFFFFFFFF, false, m, buffers, Font.DisplayMode.NORMAL, 0,
                    LightTexture.FULL_BRIGHT);
            pose.popPose();
        }

        private static String labelText(AcousticBinding binding) {
            String cueName = binding.cue().cueName();
            return cueName.isBlank() ? binding.label() : cueName;
        }

        private static void drawIcon(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1,
                                     int argb) {
            int r = (argb >> 16) & 0xFF;
            int g = (argb >> 8) & 0xFF;
            int b = argb & 0xFF;
            int a = (argb >>> 24) & 0xFF;
            vc.vertex(m, x0, y0, 0F).color(r, g, b, a).endVertex();
            vc.vertex(m, x1, y0, 0F).color(r, g, b, a).endVertex();
            vc.vertex(m, x1, y1, 0F).color(r, g, b, a).endVertex();
            vc.vertex(m, x0, y1, 0F).color(r, g, b, a).endVertex();
        }
    }
}
