package net.acousticarchitect.client.tutorial;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.client.screen.StudioKeys;
import net.acousticarchitect.client.ui.AAIcon;
import net.acousticarchitect.client.ui.AATheme;
import net.acousticarchitect.client.ui.AATooltip;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.tutorial.BlockSpec;
import net.acousticarchitect.tutorial.SceneCamera;
import net.acousticarchitect.tutorial.SceneTimeline;
import net.acousticarchitect.tutorial.TutorialAction;
import net.acousticarchitect.tutorial.TutorialChapter;
import net.acousticarchitect.tutorial.WalkCycle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.WalkAnimationState;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;

/**
 * Draws one tutorial scene into a box of the screen: the stage's blocks and entities in 3D with the game's own
 * models, then the step's visuals (zone outlines, sound rings, items, callouts, the Studio mock) as 2D overlays
 * projected with the same camera, so they sit exactly on the scene.
 *
 * <p>Everything that needs a lookup or a string is prepared in {@link #setChapter} and {@link #enterStep}; a frame
 * in steady state only reads those caches (the vanilla block and entity renderers do their own work).
 */
public final class TutorialSceneRenderer {
    private static final Matrix4f FLIP_Y = new Matrix4f().scaling(1f, -1f, 1f);
    private static final int SEGMENTS = 32;
    private static final float[] COS = new float[SEGMENTS + 1], SIN = new float[SEGMENTS + 1];
    private static final int[] BOX_FACES = {0, 1, 3, 2, 4, 5, 7, 6, 0, 2, 6, 4, 1, 3, 7, 5, 0, 1, 5, 4, 2, 3, 7, 6};
    private static final int[] BOX_EDGES = {0, 1, 2, 3, 4, 5, 6, 7, 0, 2, 1, 3, 4, 6, 5, 7, 0, 4, 1, 5, 2, 6, 3, 7};
    /** Frames of the click hint's cycle, in ticks: the button is down for the first part. */
    private static final float CLICK_CYCLE = 30f, CLICK_DOWN = 10f;
    private static final int ROW_PITCH = TutorialLayout.MOCK_ROW_PITCH;
    /** The warm wash over a lit lamp. */
    private static final int LAMP_GLOW = 0xFFD98A;

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double a = Math.PI * 2.0 * i / SEGMENTS;
            COS[i] = (float) Math.cos(a);
            SIN[i] = (float) Math.sin(a);
        }
    }

    /** The texts of one {@code studio} mock, fitted to the panel's width when the step starts. */
    private static final class Mock {
        String title = "";
        String[] labels = new String[0];
        String[] values = new String[0];
        int[] labelWidths = new int[0];
    }

    private final Minecraft mc = Minecraft.getInstance();
    private final SceneCamera cam = new SceneCamera();
    private final Quaternionf qx = new Quaternionf(), qy = new Quaternionf();
    private final float[] px = new float[8], py = new float[8];

    private final IdentityHashMap<BlockSpec, BlockState> states = new IdentityHashMap<>();
    private final Map<String, ItemStack> stacks = new HashMap<>();
    private final Map<String, Entity> entities = new HashMap<>();
    /**
     * One display block entity per block state that has a renderer (chests, bells, signs, banners, skulls...), made the
     * first time the state is drawn in a chapter. A state maps to null when it has no block entity or its renderer
     * failed, so the lookup is a single map read afterwards.
     */
    private final IdentityHashMap<BlockState, BlockEntity> blockEntities = new IdentityHashMap<>();
    private final List<String> problems = new ArrayList<>();
    @Nullable
    private TutorialChapter chapter;
    @Nullable
    private BlockState floor;

    // Per-step caches, parallel to the timeline's visuals.
    private String[] texts = new String[0];
    private int[] textWidths = new int[0];
    private ItemStack[] visualStacks = new ItemStack[0];
    private Entity[] visualEntities = new Entity[0];
    private Mock[] mocks = new Mock[0];
    /** The limb swing phase and amount each entity visual was last drawn with (0 for one that stands). */
    private float[] limbPositions = new float[0], limbSpeeds = new float[0];
    /** The block state each of the timeline's cells was last drawn with; null where the cell was empty. */
    private BlockState[] drawnStates = new BlockState[0];
    private int drawnCount;
    private int panelWidth;

    /** Problems found while resolving ids (unknown block, property, item, entity): for the log and the dev run. */
    public List<String> problems() {
        return problems;
    }

    public SceneCamera camera() {
        return cam;
    }

    public void setChapter(TutorialChapter next) {
        chapter = next;
        states.clear();
        stacks.clear();
        entities.clear();
        blockEntities.clear();
        floor = state(next.scene().floor());
    }

    /** Builds the caches for the step the timeline has just entered. {@code viewW} is the viewport's width. */
    public void enterStep(SceneTimeline timeline, Font font, int viewW) {
        int n = timeline.visualCount();
        texts = new String[n];
        textWidths = new int[n];
        visualStacks = new ItemStack[n];
        visualEntities = new Entity[n];
        mocks = new Mock[n];
        limbPositions = new float[n];
        limbSpeeds = new float[n];
        if (drawnStates.length < timeline.cellCount()) {
            drawnStates = new BlockState[timeline.cellCount()];
        }
        drawnCount = 0;
        panelWidth = Math.max(116, Math.min(176, (int) (viewW * 0.42f)));
        for (int i = 0; i < n; i++) {
            TutorialAction a = timeline.visual(i);
            switch (a.type) {
                case CALLOUT -> {
                    texts[i] = AATheme.fit(font, I18n.get(a.textKey), Math.max(40, viewW - 40));
                    textWidths[i] = font.width(texts[i]);
                }
                case ITEM -> {
                    visualStacks[i] = stack(a.target);
                    if (a.click != TutorialAction.Click.NONE) {
                        texts[i] = I18n.get(StudioKeys.SCREEN + "tutorial.click."
                                + a.click.name().toLowerCase(Locale.ROOT));
                        textWidths[i] = font.width(texts[i]);
                    }
                }
                case ENTITY -> visualEntities[i] = entity(a.target);
                case STUDIO -> mocks[i] = mock(a, font);
                default -> {
                }
            }
        }
        for (int i = 0; i < timeline.cellCount(); i++) {
            for (float t = 0f; t <= timeline.stepDuration() + 1f; t += 1f) {
                BlockSpec spec = timeline.cellSpec(i, t);
                if (spec != null) {
                    state(spec);
                }
            }
        }
    }

    private Mock mock(TutorialAction a, Font font) {
        Mock m = new Mock();
        int inner = panelWidth - 2 * (AATheme.PAD + 2);
        m.title = AATheme.fit(font, I18n.get(a.textKey), inner - 12);
        int n = a.rows.size();
        m.labels = new String[n];
        m.values = new String[n];
        m.labelWidths = new int[n];
        for (int r = 0; r < n; r++) {
            TutorialAction.Row row = a.rows.get(r);
            boolean split = switch (row.kind()) {
                case DROPDOWN, SLIDER, FIELD, TOGGLE -> true;
                default -> false;
            };
            m.labels[r] = AATheme.fit(font, I18n.get(row.labelKey()), split ? inner / 2 - 2 : inner - 14);
            m.labelWidths[r] = font.width(m.labels[r]);
            m.values[r] = row.valueKey() == null ? "" : AATheme.fit(font, I18n.get(row.valueKey()), inner / 2 - 14);
        }
        return m;
    }

    // ---- id resolution (cached; never per frame in steady state) ----------------------------------------------------

    private BlockState state(BlockSpec spec) {
        BlockState state = states.get(spec);
        if (state == null) {
            ResourceLocation id = CoreCodec.parseId(spec.block());
            Block block = ForgeRegistries.BLOCKS.getValue(id);
            if (block == null || !ForgeRegistries.BLOCKS.containsKey(id)) {
                problem("unknown block " + spec.block());
                block = net.minecraft.world.level.block.Blocks.MAGENTA_CONCRETE;
            }
            state = block.defaultBlockState();
            for (Map.Entry<String, String> e : spec.props().entrySet()) {
                Property<?> property = block.getStateDefinition().getProperty(e.getKey());
                if (property == null) {
                    problem(spec.block() + " has no property '" + e.getKey() + "'");
                } else {
                    BlockState changed = with(state, property, e.getValue());
                    if (changed == null) {
                        problem(spec.block() + " property '" + e.getKey() + "' cannot be '" + e.getValue() + "'");
                    } else {
                        state = changed;
                    }
                }
            }
            states.put(spec, state);
        }
        return state;
    }

    @Nullable
    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
        return property.getValue(value).map(v -> state.setValue(property, v)).orElse(null);
    }

    private ItemStack stack(String itemId) {
        ItemStack stack = stacks.get(itemId);
        if (stack == null) {
            ResourceLocation id = CoreCodec.parseId(itemId);
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null || !ForgeRegistries.ITEMS.containsKey(id)) {
                problem("unknown item " + itemId);
                stack = new ItemStack(net.minecraft.world.item.Items.BARRIER);
            } else {
                stack = new ItemStack(item);
            }
            stacks.put(itemId, stack);
        }
        return stack;
    }

    @Nullable
    private Entity entity(String entityId) {
        if (entityId.equals("player")) {
            return mc.player;
        }
        if (entities.containsKey(entityId)) {
            return entities.get(entityId);
        }
        Entity entity = null;
        ResourceLocation id = CoreCodec.parseId(entityId);
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
        if (type == null || !ForgeRegistries.ENTITY_TYPES.containsKey(id)) {
            problem("unknown entity " + entityId);
        } else if (mc.level != null) {
            try {
                entity = type.create(mc.level);
            } catch (RuntimeException e) {
                problem("entity " + entityId + " could not be created: " + e);
            }
        }
        entities.put(entityId, entity);
        return entity;
    }

    private void problem(String text) {
        String line = (chapter == null ? "?" : chapter.id()) + ".json: " + text;
        if (!problems.contains(line)) {
            problems.add(line);
            AcousticArchitect.LOG.warn("Tutorial: {}", line);
        }
    }

    // ---- frame ------------------------------------------------------------------------------------------------------

    /**
     * Draws the scene at {@code time} ticks into the step. {@code yawOffset}, {@code pitchOffset} and
     * {@code zoomFactor} are the viewer's own drag and scroll on top of the chapter's camera.
     */
    public void render(GuiGraphics g, Font font, SceneTimeline timeline, float time, float partialTick, int vx, int vy,
                       int vw, int vh, float yawOffset, float pitchOffset, float zoomFactor) {
        TutorialChapter ch = chapter;
        if (ch == null || vw < 8 || vh < 8) {
            return;
        }
        // The Studio mock takes the right of the viewport; the stage moves over to make room for it.
        float panel = 0f;
        for (int i = 0; i < timeline.visualCount(); i++) {
            if (timeline.visual(i).type == TutorialAction.Type.STUDIO) {
                panel = Math.max(panel, timeline.visualAlpha(i, time));
            }
        }
        int taken = (int) ((panelWidth + 8) * SceneTimeline.easeOut(panel));
        int size = ch.scene().size();
        float pitch = Math.max(5f, Math.min(85f, timeline.pitch(time) + pitchOffset));
        cam.set(vx, vy, vw - taken, vh, size, timeline.yaw(time) + yawOffset, pitch,
                timeline.zoom(time) * zoomFactor);

        g.flush();
        AATheme.clip(g, vx, vy, vx + vw, vy + vh);
        render3d(g, timeline, time, partialTick, size);
        // The overlays are 2D on top of everything; the scene's depth must not cut into them or later widgets.
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);

        int rightLimit = vx + vw - taken - 4;
        for (int i = 0; i < timeline.visualCount(); i++) {
            float alpha = timeline.visualAlpha(i, time);
            if (alpha <= 0f) {
                continue;
            }
            TutorialAction a = timeline.visual(i);
            float age = timeline.visualAge(i, time);
            switch (a.type) {
                case HIGHLIGHT_BOX -> box(g, a.x, a.y, a.z, a.x1, a.y1, a.z1, a.color, alpha, time, 28);
                case HIGHLIGHT_SPHERE -> sphere(g, a, alpha, time);
                case HIGHLIGHT_CYLINDER -> cylinder(g, a, alpha, time);
                case HIGHLIGHT_ROOM -> room(g, a, alpha, age, time);
                case SOUND -> sound(g, a, alpha, age, timeline.visualProgress(i, time));
                default -> {
                }
            }
        }
        for (int i = 0; i < timeline.visualCount(); i++) {
            float alpha = timeline.visualAlpha(i, time);
            if (alpha <= 0f) {
                continue;
            }
            TutorialAction a = timeline.visual(i);
            if (a.type == TutorialAction.Type.ITEM) {
                item(g, font, a, visualStacks[i], texts[i], textWidths[i], alpha, timeline.visualAge(i, time), time,
                        vx, rightLimit);
            } else if (a.type == TutorialAction.Type.ENTITY && visualEntities[i] == null) {
                cam.project(a.x, a.y + 1f, a.z);
                AAIcon.PERSON.draw(g, (int) cam.sx - 4, (int) cam.sy - 4, AATheme.TEXT);
            }
        }
        for (int i = 0; i < timeline.visualCount(); i++) {
            float alpha = timeline.visualAlpha(i, time);
            if (alpha > 0f && timeline.visual(i).type == TutorialAction.Type.CALLOUT) {
                callout(g, font, timeline.visual(i), texts[i], textWidths[i], alpha, vx, vy, rightLimit);
            }
        }
        for (int i = 0; i < timeline.visualCount(); i++) {
            float alpha = timeline.visualAlpha(i, time);
            if (alpha > 0f && timeline.visual(i).type == TutorialAction.Type.STUDIO) {
                studio(g, font, timeline.visual(i), mocks[i], alpha, time, vx, vy, vw, vh);
            }
        }
        AATheme.endClip(g);
        // Items write depth in front of the GUI plane: without this, whatever the screen draws over the scene
        // afterwards (the chapter drawer, a hint) would have item-shaped holes.
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    // ---- 3D: blocks and entities ------------------------------------------------------------------------------------

    private void render3d(GuiGraphics g, SceneTimeline timeline, float time, float partialTick, int size) {
        PoseStack pose = g.pose();
        MultiBufferSource.BufferSource buffers = g.bufferSource();
        Lighting.setupFor3DItems();
        pose.pushPose();
        pose.translate(cam.centerX(), cam.centerY(), 500f);
        pose.mulPoseMatrix(FLIP_Y);
        float s = cam.scale();
        pose.scale(s, s, s);
        pose.mulPose(qx.rotationX((float) Math.toRadians(cam.pitchDegrees())));
        pose.mulPose(qy.rotationY((float) Math.toRadians(cam.yawDegrees())));
        pose.translate(-cam.centre(), -SceneCamera.LOOK_AT_Y, -cam.centre());

        BlockState floorState = floor;
        if (floorState != null) {
            for (int x = 0; x < size; x++) {
                for (int z = 0; z < size; z++) {
                    block(pose, buffers, floorState, x, 0f, z, 1f);
                }
            }
        }
        int cells = Math.min(timeline.cellCount(), drawnStates.length);
        boolean anyGlow = false;
        for (int i = 0; i < cells; i++) {
            BlockSpec spec = timeline.cellSpec(i, time);
            BlockState state = spec == null ? null : state(spec);
            drawnStates[i] = state;
            if (state != null) {
                block(pose, buffers, state, timeline.cellX(i), timeline.cellY(i) + timeline.cellDrop(i, time),
                        timeline.cellZ(i), timeline.cellScale(i, time));
                anyGlow |= glows(state);
            }
        }
        drawnCount = cells;
        buffers.endBatch();
        if (anyGlow) {
            // Everything in a scene is drawn at full brightness, so a powered line or a lit lamp would differ from an
            // unpowered one only by its texture. The glow is what light does in the world: it makes "on" read at a
            // glance. Drawn after the blocks and depth-tested, so blocks in front still cover it.
            VertexConsumer glow = buffers.getBuffer(RenderType.gui());
            Matrix4f m = pose.last().pose();
            for (int i = 0; i < cells; i++) {
                BlockState state = drawnStates[i];
                if (state != null && glows(state) && timeline.cellScale(i, time) >= 1f
                        && timeline.cellDrop(i, time) <= 0f) {
                    glow(glow, m, state, timeline.cellX(i), timeline.cellY(i), timeline.cellZ(i), time);
                }
            }
            buffers.endBatch();
        }

        boolean anyEntity = false;
        for (int i = 0; i < timeline.visualCount(); i++) {
            TutorialAction a = timeline.visual(i);
            float alpha = timeline.visualAlpha(i, time);
            if (a.type != TutorialAction.Type.ENTITY || alpha <= 0f || visualEntities[i] == null) {
                continue;
            }
            if (!anyEntity) {
                anyEntity = true;
                Lighting.setupForEntityInInventory();
            }
            entity(pose, buffers, a, i, visualEntities[i], alpha, timeline.visualAge(i, time), partialTick);
        }
        if (anyEntity) {
            buffers.endBatch();
            Lighting.setupFor3DItems();
        }
        pose.popPose();
    }

    private void block(PoseStack pose, MultiBufferSource buffers, BlockState state, float x, float y, float z,
                       float scale) {
        RenderShape shape = state.getRenderShape();
        if (shape == RenderShape.INVISIBLE || scale <= 0f) {
            return;
        }
        BlockEntity be = blockEntity(state);
        if (shape != RenderShape.MODEL && be == null) {
            return;
        }
        pose.pushPose();
        pose.translate(x, y, z);
        if (scale < 1f) {
            pose.translate(0.5f, 0.5f, 0.5f);
            pose.scale(scale, scale, scale);
            pose.translate(-0.5f, -0.5f, -0.5f);
        }
        if (shape == RenderShape.MODEL) {
            mc.getBlockRenderer().renderSingleBlock(state, pose, buffers, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        }
        if (be != null) {
            try {
                // Same call the item renderer uses for chests in an inventory: draws the block entity in model space.
                mc.getBlockEntityRenderDispatcher().renderItem(be, pose, buffers, LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY);
            } catch (RuntimeException e) {
                blockEntities.put(state, null);
                problems.add("block entity of " + state + " failed to render: " + e);
                AcousticArchitect.LOG.warn("Tutorial: could not draw the block entity of {}", state, e);
            }
        }
        pose.popPose();
    }

    /** Redstone dust carrying a signal and lit redstone lamps glow. */
    private static boolean glows(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof RedStoneWireBlock) {
            return state.getValue(RedStoneWireBlock.POWER) > 0;
        }
        return block instanceof RedstoneLampBlock && state.getValue(RedstoneLampBlock.LIT);
    }

    private static void glow(VertexConsumer vc, Matrix4f m, BlockState state, int x, int y, int z, float time) {
        float beat = 0.5f + 0.5f * (float) Math.sin(time * 0.25f - (x + z) * 0.9f);
        if (state.getBlock() instanceof RedStoneWireBlock) {
            // A red wash on the ground under the dust, stronger the stronger the signal.
            int power = state.getValue(RedStoneWireBlock.POWER);
            int colour = argb(RedStoneWireBlock.getColorForPower(power),
                    (0.16f + 0.08f * beat) * (0.35f + 0.65f * power / 15f));
            float h = y + 0.03f;
            quad3d(vc, m, x, h, z, x, h, z + 1f, x + 1f, h, z + 1f, x + 1f, h, z, colour);
            return;
        }
        // A thin warm shell around the lamp.
        int colour = argb(LAMP_GLOW, 0.14f + 0.08f * beat);
        float e = 0.012f, x0 = x - e, y0 = y - e, z0 = z - e, x1 = x + 1f + e, y1 = y + 1f + e, z1 = z + 1f + e;
        quad3d(vc, m, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, colour);
        quad3d(vc, m, x0, y0, z0, x0, y0, z1, x1, y0, z1, x1, y0, z0, colour);
        quad3d(vc, m, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, colour);
        quad3d(vc, m, x0, y0, z1, x0, y1, z1, x1, y1, z1, x1, y0, z1, colour);
        quad3d(vc, m, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, colour);
        quad3d(vc, m, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, colour);
    }

    /**
     * A flat-coloured quad in the scene, in both windings: the GUI render type culls back faces and the camera may be
     * on either side. Only the face toward the viewer survives, so nothing is blended twice.
     */
    private static void quad3d(VertexConsumer vc, Matrix4f m, float ax, float ay, float az, float bx, float by,
                               float bz, float cx, float cy, float cz, float dx, float dy, float dz, int argb) {
        vertex3d(vc, m, ax, ay, az, argb);
        vertex3d(vc, m, bx, by, bz, argb);
        vertex3d(vc, m, cx, cy, cz, argb);
        vertex3d(vc, m, dx, dy, dz, argb);
        vertex3d(vc, m, dx, dy, dz, argb);
        vertex3d(vc, m, cx, cy, cz, argb);
        vertex3d(vc, m, bx, by, bz, argb);
        vertex3d(vc, m, ax, ay, az, argb);
    }

    /** Transforms by hand: {@code VertexConsumer#vertex(Matrix4f, ...)} makes a Vector4f for every vertex. */
    private static void vertex3d(VertexConsumer vc, Matrix4f m, float x, float y, float z, int argb) {
        vc.vertex(m.m00() * x + m.m10() * y + m.m20() * z + m.m30(), m.m01() * x + m.m11() * y + m.m21() * z + m.m31(),
                m.m02() * x + m.m12() * y + m.m22() * z + m.m32()).color(argb).endVertex();
    }

    /** The display block entity for {@code state}, or null when it has none with a renderer. */
    @Nullable
    private BlockEntity blockEntity(BlockState state) {
        if (blockEntities.containsKey(state)) {
            return blockEntities.get(state);
        }
        BlockEntity be = null;
        if (state.getBlock() instanceof EntityBlock entityBlock) {
            try {
                be = entityBlock.newBlockEntity(BlockPos.ZERO, state);
                if (be != null && mc.getBlockEntityRenderDispatcher().getRenderer(be) == null) {
                    be = null; // ticking-only block entities (furnaces, hoppers) draw nothing of their own
                }
                if (be != null && mc.level != null) {
                    be.setLevel(mc.level);
                }
            } catch (RuntimeException e) {
                be = null;
                problems.add("block entity of " + state + " could not be created: " + e);
            }
        }
        blockEntities.put(state, be);
        return be;
    }

    private void entity(PoseStack pose, MultiBufferSource buffers, TutorialAction a, int index, Entity entity,
                        float alpha, float age, float partialTick) {
        float x = a.x, y = a.y, z = a.z;
        float yaw = Float.isNaN(a.yaw) ? 0f : a.yaw;
        // A mob that stands has no limb swing at all; one that walks steps as far as its feet travel.
        float limbPosition = 0f, limbSpeed = 0f;
        if (a.hasTo) {
            float t = WalkCycle.progress(age, a.walk);
            x += (a.x1 - a.x) * t;
            y += (a.y1 - a.y) * t;
            z += (a.z1 - a.z) * t;
            if (Float.isNaN(a.yaw)) {
                yaw = WalkCycle.heading(a.x, a.z, a.x1, a.z1);
            }
            float distance = WalkCycle.distance(a.x, a.z, a.x1, a.z1);
            limbPosition = WalkCycle.limbPosition(age, a.walk, distance);
            limbSpeed = WalkCycle.limbSpeed(age, a.walk, distance);
        }
        limbPositions[index] = limbPosition;
        limbSpeeds[index] = limbSpeed;
        // Pose the entity for the picture, then put its real rotation back (the viewer's own player is used as is).
        float oldYaw = entity.getYRot(), oldYawO = entity.yRotO, oldPitch = entity.getXRot(), oldPitchO = entity.xRotO;
        float oldBody = 0f, oldBodyO = 0f, oldHead = 0f, oldHeadO = 0f;
        float oldLimbPosition = 0f, oldLimbSpeed = 0f, oldLimbSpeedO = 0f;
        LivingEntity living = entity instanceof LivingEntity l ? l : null;
        if (living != null) {
            WalkAnimationState walk = living.walkAnimation;
            oldLimbPosition = walk.position();
            oldLimbSpeed = walk.speed();
            oldLimbSpeedO = walk.speed(0f);
            // The model reads the phase one partial tick behind; give it exactly the phase of this frame's time.
            setWalk(walk, limbPosition + limbSpeed * (1f - partialTick), limbSpeed, limbSpeed);
            oldBody = living.yBodyRot;
            oldBodyO = living.yBodyRotO;
            oldHead = living.yHeadRot;
            oldHeadO = living.yHeadRotO;
            living.yBodyRot = yaw;
            living.yBodyRotO = yaw;
            living.yHeadRot = yaw;
            living.yHeadRotO = yaw;
        }
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        entity.setXRot(0f);
        entity.xRotO = 0f;
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        boolean hitBoxes = dispatcher.shouldRenderHitBoxes();
        dispatcher.setRenderShadow(false);
        dispatcher.setRenderHitBoxes(false);
        float scale = SceneTimeline.easeOut(alpha);
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale(scale, scale, scale);
        try {
            dispatcher.render(entity, 0.0, 0.0, 0.0, 0f, partialTick, pose, buffers, LightTexture.FULL_BRIGHT);
        } catch (RuntimeException e) {
            problem("entity " + a.target + " could not be drawn: " + e);
        }
        pose.popPose();
        dispatcher.setRenderShadow(true);
        dispatcher.setRenderHitBoxes(hitBoxes);
        entity.setYRot(oldYaw);
        entity.yRotO = oldYawO;
        entity.setXRot(oldPitch);
        entity.xRotO = oldPitchO;
        if (living != null) {
            living.yBodyRot = oldBody;
            living.yBodyRotO = oldBodyO;
            living.yHeadRot = oldHead;
            living.yHeadRotO = oldHeadO;
            setWalk(living.walkAnimation, oldLimbPosition, oldLimbSpeedO, oldLimbSpeed);
        }
    }

    /**
     * Puts a walk animation at a phase and swing amount. The state has no setter for its phase or its previous
     * speed, but {@code update} with a factor of 1 remembers the speed it had and moves the phase by exactly the speed
     * it is given.
     */
    private static void setWalk(WalkAnimationState walk, float position, float speedOld, float speed) {
        walk.setSpeed(speedOld);
        walk.update(position - walk.position(), 1f);
        walk.setSpeed(speed);
    }

    // ---- what was drawn (read by the dev end-to-end run) -------------------------------------------------------------

    /** The limb swing phase the entity of visual {@code i} was last drawn with; it grows while the entity walks. */
    public float limbPosition(int i) {
        return i >= 0 && i < limbPositions.length ? limbPositions[i] : 0f;
    }

    /** The limb swing amount (0..1) the entity of visual {@code i} was last drawn with; 0 means it stood still. */
    public float limbSpeed(int i) {
        return i >= 0 && i < limbSpeeds.length ? limbSpeeds[i] : 0f;
    }

    /** The block state last drawn at a scene position, or null when no block was drawn there. */
    @Nullable
    public BlockState drawnState(SceneTimeline timeline, int x, int y, int z) {
        int cells = Math.min(drawnCount, timeline.cellCount());
        for (int i = 0; i < cells; i++) {
            if (timeline.cellX(i) == x && timeline.cellY(i) == y && timeline.cellZ(i) == z) {
                return drawnStates[i];
            }
        }
        return null;
    }

    // ---- 2D overlays -------------------------------------------------------------------------------------------------

    private static int argb(int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, (int) (alpha * 255f)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    /** A zone box: faint faces and bright edges, like the world overlay. It settles in from slightly oversized. */
    private void box(GuiGraphics g, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, float alpha,
                     float time, int faceAlpha) {
        float grow = 0.02f + (1f - SceneTimeline.easeOut(alpha)) * 0.3f;
        for (int i = 0; i < 8; i++) {
            cam.project((i & 1) == 0 ? x0 - grow : x1 + grow, (i & 2) == 0 ? y0 - grow : y1 + grow,
                    (i & 4) == 0 ? z0 - grow : z1 + grow);
            px[i] = cam.sx;
            py[i] = cam.sy;
        }
        if (faceAlpha > 0) {
            int face = argb(rgb, alpha * faceAlpha / 255f);
            for (int f = 0; f < BOX_FACES.length; f += 4) {
                int a = BOX_FACES[f], b = BOX_FACES[f + 1], c = BOX_FACES[f + 2], d = BOX_FACES[f + 3];
                AATheme.quad2d(g, px[a], py[a], px[b], py[b], px[c], py[c], px[d], py[d], face);
            }
        }
        int line = argb(rgb, alpha * (0.8f + 0.12f * (float) Math.sin(time * 0.16f)));
        for (int e = 0; e < BOX_EDGES.length; e += 2) {
            int a = BOX_EDGES[e], b = BOX_EDGES[e + 1];
            AATheme.line(g, px[a], py[a], px[b], py[b], 1.5f, line);
        }
    }

    /** A circle of {@code radius} around a point, in the plane 0 = XZ (flat), 1 = XY, 2 = YZ. */
    private void ring(GuiGraphics g, float cx, float cy, float cz, float radius, int plane, float width, int argb) {
        float lastX = 0f, lastY = 0f;
        for (int i = 0; i <= SEGMENTS; i++) {
            float u = COS[i] * radius, v = SIN[i] * radius;
            switch (plane) {
                case 0 -> cam.project(cx + u, cy, cz + v);
                case 1 -> cam.project(cx + u, cy + v, cz);
                default -> cam.project(cx, cy + u, cz + v);
            }
            if (i > 0) {
                AATheme.line(g, lastX, lastY, cam.sx, cam.sy, width, argb);
            }
            lastX = cam.sx;
            lastY = cam.sy;
        }
    }

    /** A filled flat disc (XZ plane). */
    private void disc(GuiGraphics g, float cx, float cy, float cz, float radius, int argb) {
        cam.project(cx, cy, cz);
        float mx = cam.sx, my = cam.sy, lastX = 0f, lastY = 0f;
        for (int i = 0; i <= SEGMENTS; i++) {
            cam.project(cx + COS[i] * radius, cy, cz + SIN[i] * radius);
            if (i > 0) {
                AATheme.quad2d(g, mx, my, lastX, lastY, cam.sx, cam.sy, cam.sx, cam.sy, argb);
            }
            lastX = cam.sx;
            lastY = cam.sy;
        }
    }

    private void sphere(GuiGraphics g, TutorialAction a, float alpha, float time) {
        float r = a.radius * (1f + (1f - SceneTimeline.easeOut(alpha)) * 0.15f);
        int line = argb(a.color, alpha * (0.8f + 0.12f * (float) Math.sin(time * 0.16f)));
        // The silhouette of a sphere under an orthographic camera is a circle on screen.
        cam.project(a.x, a.y, a.z);
        float mx = cam.sx, my = cam.sy, sr = r * cam.scale(), lastX = 0f, lastY = 0f;
        int fill = argb(a.color, alpha * 0.12f);
        for (int i = 0; i <= SEGMENTS; i++) {
            float x = mx + COS[i] * sr, y = my + SIN[i] * sr;
            if (i > 0) {
                AATheme.quad2d(g, mx, my, lastX, lastY, x, y, x, y, fill);
                AATheme.line(g, lastX, lastY, x, y, 1.5f, line);
            }
            lastX = x;
            lastY = y;
        }
        int inner = argb(a.color, alpha * 0.45f);
        ring(g, a.x, a.y, a.z, r, 0, 1f, inner);
        ring(g, a.x, a.y, a.z, r, 1, 1f, inner);
        ring(g, a.x, a.y, a.z, r, 2, 1f, inner);
    }

    private void cylinder(GuiGraphics g, TutorialAction a, float alpha, float time) {
        float r = a.radius * (1f + (1f - SceneTimeline.easeOut(alpha)) * 0.15f);
        int line = argb(a.color, alpha * (0.8f + 0.12f * (float) Math.sin(time * 0.16f)));
        disc(g, a.x, a.y + 0.02f, a.z, r, argb(a.color, alpha * 0.10f));
        disc(g, a.x, a.y + a.height, a.z, r, argb(a.color, alpha * 0.10f));
        ring(g, a.x, a.y + 0.02f, a.z, r, 0, 1.5f, line);
        ring(g, a.x, a.y + a.height, a.z, r, 0, 1.5f, line);
        int rib = argb(a.color, alpha * 0.5f);
        for (int i = 0; i < SEGMENTS; i += SEGMENTS / 8) {
            cam.project(a.x + COS[i] * r, a.y + 0.02f, a.z + SIN[i] * r);
            float bx = cam.sx, by = cam.sy;
            cam.project(a.x + COS[i] * r, a.y + a.height, a.z + SIN[i] * r);
            AATheme.line(g, bx, by, cam.sx, cam.sy, 1f, rib);
        }
    }

    /** A flood room: the fill spreads over the floor from the seed, one block of distance every two ticks. */
    private void room(GuiGraphics g, TutorialAction a, float alpha, float age, float time) {
        float y = a.y + 0.03f;
        int tile = a.color;
        for (int x = (int) a.x; x < (int) a.x1; x++) {
            for (int z = (int) a.z; z < (int) a.z1; z++) {
                float reach = (age - (Math.abs(x - a.seedX) + Math.abs(z - a.seedZ)) * 2f) / 4f;
                if (reach <= 0f) {
                    continue;
                }
                int colour = argb(tile, alpha * 0.26f * Math.min(1f, reach));
                cam.project(x + 0.06f, y, z + 0.06f);
                float ax = cam.sx, ay = cam.sy;
                cam.project(x + 0.94f, y, z + 0.06f);
                float bx = cam.sx, by = cam.sy;
                cam.project(x + 0.94f, y, z + 0.94f);
                float cx = cam.sx, cy = cam.sy;
                cam.project(x + 0.06f, y, z + 0.94f);
                AATheme.quad2d(g, ax, ay, bx, by, cx, cy, cam.sx, cam.sy, colour);
            }
        }
        float span = (a.x1 - a.x) + (a.z1 - a.z);
        float outline = Math.max(0f, Math.min(1f, (age - span * 2f) / 6f));
        if (outline > 0f) {
            box(g, a.x, a.y, a.z, a.x1, a.y1, a.z1, a.color, alpha * outline, time, 0);
        }
    }

    /** Sound: three rings spreading over the ground from the source, with a note badge at the source. */
    private void sound(GuiGraphics g, TutorialAction a, float alpha, float age, float progress) {
        float level = switch (a.fade) {
            case IN -> progress;
            case OUT -> 1f - progress;
            case NONE -> 1f;
        };
        for (int k = 0; k < 3; k++) {
            float phase = age / 32f + k / 3f;
            phase -= (float) Math.floor(phase);
            float radius = 0.3f + phase * (1.2f + 1.4f * level);
            ring(g, a.x, a.y, a.z, radius, 0, 1.5f, argb(a.color, alpha * level * (1f - phase) * 0.9f));
        }
        cam.project(a.x, a.y, a.z);
        int bx = (int) cam.sx - 6, by = (int) cam.sy - 6;
        AATheme.rect(g, bx, by, bx + 12, by + 12, argb(0x0C0E13, alpha * 0.85f));
        AATheme.outline(g, bx, by, 12, 12, argb(a.color, alpha * (0.35f + 0.65f * level)));
        AAIcon.NOTE.draw(g, bx + 2, by + 2, argb(a.color, alpha * (0.35f + 0.65f * level)));
    }

    private void item(GuiGraphics g, Font font, TutorialAction a, ItemStack stack, @Nullable String hint,
                      int hintWidth, float alpha, float age, float time, int vx, int rightLimit) {
        cam.project(a.x, a.y, a.z);
        float ix = cam.sx, iy = cam.sy + (float) Math.sin(time * 0.12f) * 1.5f;
        float cycle = age % CLICK_CYCLE;
        boolean down = a.click != TutorialAction.Click.NONE && cycle < CLICK_DOWN;
        if (down) {
            // The click: a ring that spreads from the item and a small dip of the item itself.
            float p = cycle / CLICK_DOWN, r = 7f * itemScale() + 12f * p, lastX = 0f, lastY = 0f;
            int ringColour = argb(AATheme.ACCENT_HOVER, alpha * (1f - p) * 0.9f);
            for (int i = 0; i <= SEGMENTS; i += 2) {
                float x = ix + COS[i] * r, y = iy + SIN[i] * r;
                if (i > 0) {
                    AATheme.line(g, lastX, lastY, x, y, 1.5f, ringColour);
                }
                lastX = x;
                lastY = y;
            }
            iy += 1.5f * (1f - p);
        }
        float scale = itemScale() * SceneTimeline.easeOut(alpha);
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(ix, iy, 0f);
        pose.scale(scale, scale, 1f);
        g.renderItem(stack, -8, -8);
        pose.popPose();
        if (hint == null || alpha < 0.6f) {
            return;
        }
        // The hint pill under the item: a little mouse with the button to press lit, and the words.
        int w = 12 + 4 + hintWidth + 2 * AATheme.PAD, h = 15;
        int x = Math.max(vx + 4, Math.min((int) ix - w / 2, rightLimit - w));
        int y = (int) (cam.sy - 8f * itemScale()) - 5 - h;
        AATooltip.drawBox(g, x, y, w, h);
        int mx = x + AATheme.PAD, my = y + 2;
        AATheme.rect(g, mx + 1, my, mx + 8, my + 11, AATheme.BORDER_STRONG);
        AATheme.rect(g, mx, my + 1, mx + 9, my + 10, AATheme.BORDER_STRONG);
        AATheme.rect(g, mx + 1, my + 1, mx + 8, my + 10, AATheme.RAISED);
        boolean left = a.click == TutorialAction.Click.LEFT;
        int lit = down ? AATheme.ACCENT_HOVER : AATheme.ACCENT_PRESSED;
        AATheme.rect(g, left ? mx + 1 : mx + 5, my + 1, left ? mx + 4 : mx + 8, my + 5, lit);
        AATheme.rect(g, mx + 4, my + 1, mx + 5, my + 5, AATheme.BORDER_STRONG);
        AATheme.rect(g, mx + 1, my + 5, mx + 8, my + 6, AATheme.BORDER_STRONG);
        AATheme.text(g, font, hint, mx + 13, y + 4, AATheme.TEXT);
    }

    /** How much bigger than its 16 pixels an item is drawn: about a block across, never tiny. */
    private float itemScale() {
        return Math.max(1.5f, cam.scale() / 14f);
    }

    private void callout(GuiGraphics g, Font font, TutorialAction a, String text, int textWidth, float alpha, int vx,
                         int vy, int rightLimit) {
        cam.project(a.x, a.y, a.z);
        float ax = cam.sx, ay = cam.sy;
        float ease = SceneTimeline.easeOut(alpha);
        int w = textWidth + 11, h = 13;
        // Labels lean away from the middle of the stage, so two callouts on opposite sides never cross.
        boolean toRight = ax >= cam.centerX() ? ax + 18 + w <= rightLimit : ax - 18 - w < vx + 4;
        int lx = toRight ? (int) ax + 18 : (int) ax - 18 - w;
        lx = Math.max(vx + 4, Math.min(lx, rightLimit - w));
        int ly = Math.max(vy + 4, (int) ay - 20 + (int) ((1f - ease) * 5f));
        float ex = toRight ? lx : lx + w, ey = ly + h - 1;
        int colour = argb(a.color, alpha);
        AATheme.line(g, ax, ay, ax + (ex - ax) * ease, ay + (ey - ay) * ease, 1f, colour);
        AATheme.rect(g, (int) ax - 2, (int) ay - 2, (int) ax + 3, (int) ay + 3, argb(0x06070A, alpha));
        AATheme.rect(g, (int) ax - 1, (int) ay - 1, (int) ax + 2, (int) ay + 2, colour);
        if (alpha > 0.55f) {
            AATooltip.drawBox(g, lx, ly, w, h);
            AATheme.rect(g, lx + 1, ly + 1, lx + 3, ly + h - 1, colour);
            AATheme.text(g, font, text, lx + 6, ly + 3, AATheme.TEXT);
        }
    }

    /** A framed mock of one Studio panel with the real widget names, sliding in on the right of the viewport. */
    private void studio(GuiGraphics g, Font font, TutorialAction a, Mock m, float alpha, float time, int vx, int vy,
                        int vw, int vh) {
        int w = panelWidth, rows = a.rows.size();
        int headerH = TutorialLayout.MOCK_HEADER_H;
        // In a short scene only some rows fit: show the ones around the row the step points at.
        int visible = TutorialLayout.mockVisibleRows(rows, vh);
        int first = TutorialLayout.mockFirstRow(rows, visible, a.pointer);
        int h = TutorialLayout.mockHeight(visible, visible < rows);
        int x = vx + vw - w - 6 + (int) ((1f - SceneTimeline.easeOut(alpha)) * (w + 8));
        int y = vy + TutorialLayout.MOCK_INSET;
        AATheme.rect(g, x + 2, y + 3, x + w + 2, y + h + 3, AATheme.SHADE);
        AATheme.panel(g, x, y, w, h);
        AATheme.panelHeader(g, x, y, w, headerH);
        AAIcon.NOTE.draw(g, x + AATheme.PAD + 1, y + 5, AATheme.ACCENT);
        AATheme.text(g, font, m.title, x + AATheme.PAD + 13, y + 5, AATheme.TEXT);
        int ix = x + AATheme.PAD + 2, iw = w - 2 * (AATheme.PAD + 2);
        if (visible < rows) {
            // Arrows in the strip under the rows say which way the rest of the panel continues.
            int my = y + h - TutorialLayout.MOCK_MORE_H - 1, mx = x + w / 2;
            if (first > 0) {
                arrow(g, first + visible < rows ? mx - 8 : mx - 2, my, true);
            }
            if (first + visible < rows) {
                arrow(g, first > 0 ? mx + 3 : mx - 2, my, false);
            }
        }
        for (int r = first; r < first + visible; r++) {
            int ry = y + headerH + AATheme.PAD + (r - first) * ROW_PITCH;
            row(g, font, a.rows.get(r).kind(), m.labels[r], m.labelWidths[r], m.values[r], ix, ry, iw, r);
            if (r == a.pointer) {
                // The pointer: a breathing accent frame around the row and an arrow nudging at it from outside.
                float beat = 0.5f + 0.5f * (float) Math.sin(time * 0.22f);
                AATheme.outline(g, ix - 2, ry - 1, iw + 4, AATheme.CTRL_H + 2,
                        AATheme.mix(AATheme.ACCENT_PRESSED, AATheme.ACCENT_HOVER, beat));
                int px0 = x - 12 + (int) (beat * 3f);
                AATheme.rect(g, px0 - 1, ry + 3, px0 + 9, ry + 13, AATheme.BORDER_DARK);
                AAIcon.CHEVRON_RIGHT.draw(g, px0, ry + 4, AATheme.ACCENT_HOVER);
            }
        }
    }

    /** A 5x3 arrowhead pointing up or down. */
    private static void arrow(GuiGraphics g, int x, int y, boolean up) {
        for (int i = 0; i < 3; i++) {
            int inset = up ? 2 - i : i;
            AATheme.rect(g, x + inset, y + i, x + 5 - inset, y + i + 1, AATheme.TEXT_MUTED);
        }
    }

    private static void row(GuiGraphics g, Font font, TutorialAction.RowKind kind, String label, int labelWidth,
                            String value, int x, int y, int w, int index) {
        int textY = y + AATheme.TEXT_DY, half = w / 2;
        switch (kind) {
            case SECTION -> {
                AATheme.text(g, font, label, x, textY + 1, AATheme.TEXT_MUTED);
                AATheme.rect(g, x + labelWidth + 4, y + 9, x + w, y + 10, AATheme.BORDER);
            }
            case TAB -> {
                AATheme.rect(g, x, y, x + w, y + AATheme.CTRL_H, AATheme.RAISED);
                AATheme.rect(g, x, y, x + w, y + 1, AATheme.HILITE);
                AATheme.rect(g, x, y + AATheme.CTRL_H - 2, x + w, y + AATheme.CTRL_H, AATheme.ACCENT);
                AATheme.text(g, font, label, x + (w - labelWidth) / 2, textY - 1, AATheme.TEXT);
            }
            case BUTTON -> {
                AATheme.rect(g, x, y, x + w, y + AATheme.CTRL_H, AATheme.ACCENT);
                AATheme.rect(g, x, y, x + w, y + 1, 0x40FFFFFF);
                AATheme.rect(g, x, y + AATheme.CTRL_H - 1, x + w, y + AATheme.CTRL_H, AATheme.ACCENT_PRESSED);
                AATheme.text(g, font, label, x + (w - labelWidth) / 2, textY, AATheme.TEXT_ON_ACCENT);
            }
            case DROPDOWN -> {
                AATheme.text(g, font, label, x, textY, AATheme.TEXT_DIM);
                AATheme.rect(g, x + half, y, x + w, y + AATheme.CTRL_H, AATheme.RAISED);
                AATheme.outline(g, x + half, y, w - half, AATheme.CTRL_H, AATheme.BORDER);
                AATheme.text(g, font, value, x + half + 4, textY, AATheme.TEXT);
                AAIcon.CHEVRON_DOWN.draw(g, x + w - 11, y + 4, AATheme.TEXT_DIM);
            }
            case SLIDER -> {
                AATheme.text(g, font, label, x, textY, AATheme.TEXT_DIM);
                AATheme.well(g, x + half, y + 4, w - half, 8);
                // Each slider rests at its own level so a column of them does not look like a bar chart.
                int fill = (int) ((w - half - 2) * (0.45f + 0.12f * ((index * 5) % 4)));
                AATheme.rect(g, x + half + 1, y + 5, x + half + 1 + fill, y + 11, AATheme.ACCENT_DIM);
                AATheme.rect(g, x + half + fill - 1, y + 2, x + half + fill + 3, y + 14, AATheme.ACCENT);
            }
            case TOGGLE -> {
                boolean on = !value.isEmpty();
                AATheme.text(g, font, label, x, textY, AATheme.TEXT_DIM);
                int sx = x + w - 22;
                AATheme.rect(g, sx, y + 3, sx + 22, y + 13, on ? AATheme.ACCENT_DIM : AATheme.WELL);
                AATheme.outline(g, sx, y + 3, 22, 10, on ? AATheme.ACCENT : AATheme.BORDER);
                int knob = on ? sx + 13 : sx + 2;
                AATheme.rect(g, knob, y + 5, knob + 7, y + 11, on ? AATheme.ACCENT_HOVER : AATheme.TEXT_MUTED);
            }
            case FIELD -> {
                AATheme.text(g, font, label, x, textY, AATheme.TEXT_DIM);
                AATheme.well(g, x + half, y, w - half, AATheme.CTRL_H);
                AATheme.text(g, font, value, x + half + 4, textY, AATheme.TEXT);
            }
            case LIST_ROW -> {
                AATheme.rect(g, x, y, x + w, y + AATheme.CTRL_H, (index & 1) == 0 ? AATheme.WELL : AATheme.BG);
                AAIcon.PLAY.draw(g, x + 4, y + 4, AATheme.TEXT_DIM);
                AATheme.text(g, font, label, x + 16, textY, AATheme.TEXT);
            }
        }
    }
}
