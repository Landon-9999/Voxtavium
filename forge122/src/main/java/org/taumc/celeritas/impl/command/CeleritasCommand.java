package org.taumc.celeritas.impl.command;

import net.irisshaders.iris.IrisVintage;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.embeddedt.embeddium.impl.gl.profiling.GpuProfiler;
import org.taumc.celeritas.impl.benchmark.BenchmarkRecorder;
import org.taumc.celeritas.impl.render.terrain.BlockRenderToggle;
import org.taumc.celeritas.impl.render.terrain.TileEntityRenderToggle;

import java.util.ArrayList;
import java.util.List;

public class CeleritasCommand extends CommandBase {
    private static final List<String> BENCHMARK_SCENARIOS = List.of(
            "static-photon-tower",
            "static-solas-tower",
            "entity-shadow",
            "chunk-reload",
            "camera-region-movement",
            "shader-reload",
            "java21-gc");

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public String getName() {
        return "voxtavium";
    }

    @Override
    public List<String> getAliases() {
        return List.of("celeritas");
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/voxtavium <block|tileentity|mapping|gpustats|benchmark>";
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args,
            @Nullable BlockPos targetPos) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, List.of("block", "tileentity", "mapping", "gpustats", "benchmark"));
        }

        if ("mapping".equals(args[0])) {
            if (args.length == 2) return getListOfStringsMatchingLastWord(args, List.of("block", "item", "dimension"));
            if (args.length == 3) return getListOfStringsMatchingLastWord(args, List.of("copy"));
            return List.of();
        }

        if ("benchmark".equals(args[0])) {
            if (args.length == 2) {
                return getListOfStringsMatchingLastWord(args, List.of("start", "status", "cancel"));
            }
            if (args.length == 3 && "start".equals(args[1])) {
                return getListOfStringsMatchingLastWord(args, BENCHMARK_SCENARIOS);
            }
            return List.of();
        }

        if (args.length == 2 && "gpustats".equals(args[0])) {
            return getListOfStringsMatchingLastWord(args, List.of("on", "off"));
        }

        if (args.length != 2) {
            return List.of();
        }

        List<String> choices;
        if ("block".equals(args[0])) {
            choices = new ArrayList<>(BlockRenderToggle.registeredIds());
        } else if ("tileentity".equals(args[0])) {
            choices = new ArrayList<>(TileEntityRenderToggle.loadedIds());
        } else {
            return List.of();
        }

        choices.add("list");
        choices.add("clear");
        return getListOfStringsMatchingLastWord(args, choices);
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(new TextComponentString(getUsage(sender)));
            return;
        }

        if ("mapping".equals(args[0])) {
            handleMapping(sender, args);
            return;
        }

        if ("block".equals(args[0])) {
            handleBlock(sender, args);
            return;
        }

        if ("tileentity".equals(args[0])) {
            handleTileEntity(sender, args);
            return;
        }

        if ("gpustats".equals(args[0])) {
            handleGpuStats(sender, args);
            return;
        }

        if ("benchmark".equals(args[0])) {
            handleBenchmark(sender, args);
            return;
        }

        sender.sendMessage(new TextComponentString(getUsage(sender)));
    }

    private static void handleMapping(ICommandSender sender, String[] args) {
        if (args.length < 2 || args.length > 3 || (args.length == 3 && !"copy".equals(args[2]))
                || !("block".equals(args[1]) || "item".equals(args[1]) || "dimension".equals(args[1]))) {
            sender.sendMessage(new TextComponentString("/voxtavium mapping <block|item|dimension> [copy]"));
            return;
        }
        String key;
        if ("block".equals(args[1])) {
            IBlockState state = getTargetedBlockState();
            if (state == null || state.getBlock().getRegistryName() == null) {
                sender.sendMessage(new TextComponentString("Look at a registered block or liquid"));
                return;
            }
            key = state.getBlock().getRegistryName().toString();
            sendMappingValue(sender, "Block mapping key: ", key);
            sendMappingValue(sender, "Block state: ", state.toString());
        } else if ("item".equals(args[1])) {
            var player = Minecraft.getMinecraft().player;
            if (player == null || player.getHeldItemMainhand().isEmpty()) {
                sender.sendMessage(new TextComponentString("Hold an item in your main hand"));
                return;
            }
            ResourceLocation id = player.getHeldItemMainhand().getItem().getRegistryName();
            if (id == null) {
                sender.sendMessage(new TextComponentString("The held item has no registry ID"));
                return;
            }
            key = id.toString();
            sendMappingValue(sender, "Item mapping key: ", key);
        } else {
            var world = Minecraft.getMinecraft().world;
            if (world == null) {
                sender.sendMessage(new TextComponentString("Join a world to inspect its dimension"));
                return;
            }
            var id = IrisVintage.getProviderDimensionKey(world);
            key = id.getNamespace() + ":" + id.getName();
            sendMappingValue(sender, "Dimension mapping key: ", key);
            sendMappingValue(sender, "Numeric dimension ID: ", Integer.toString(world.provider.getDimension()));
        }
        if (args.length == 3) {
            GuiScreen.setClipboardString(key);
            sender.sendMessage(new TextComponentString("Copied mapping key: " + key));
        }
    }

    private static void sendMappingValue(ICommandSender sender, String label, String value) {
        var text = new TextComponentString(value);
        text.getStyle().setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, value)).setUnderlined(true);
        sender.sendMessage(new TextComponentString(label).appendSibling(text));
    }

    private static void handleGpuStats(ICommandSender sender, String[] args) {
        if (BenchmarkRecorder.isActive()) {
            sender.sendMessage(new TextComponentString("GPU stats cannot be changed during a benchmark"));
            return;
        }

        boolean enabled;

        if (args.length == 1) {
            enabled = !GpuProfiler.isEnabled();
        } else if ("on".equals(args[1])) {
            enabled = true;
        } else if ("off".equals(args[1])) {
            enabled = false;
        } else {
            sender.sendMessage(new TextComponentString("/voxtavium gpustats [on|off]"));
            return;
        }

        GpuProfiler.setEnabled(enabled);
        sender.sendMessage(new TextComponentString("Voxtavium GPU stats " + (enabled
                ? "enabled; open F3 to view them"
                : "disabled")));
    }

    private static void handleBenchmark(ICommandSender sender, String[] args) {
        if (args.length == 2 && "status".equals(args[1])) {
            sender.sendMessage(new TextComponentString(BenchmarkRecorder.getStatus()));
            return;
        }

        if (args.length == 2 && "cancel".equals(args[1])) {
            try {
                BenchmarkRecorder.cancel();
                sender.sendMessage(new TextComponentString("Voxtavium benchmark cancelled"));
            } catch (IllegalStateException exception) {
                sender.sendMessage(new TextComponentString(exception.getMessage()));
            }
            return;
        }

        if (args.length < 3 || args.length > 5 || !"start".equals(args[1])) {
            sender.sendMessage(new TextComponentString(
                    "/voxtavium benchmark start <scenario> [warmupFrames] [captureFrames]"));
            return;
        }

        int warmupFrames = BenchmarkRecorder.DEFAULT_WARMUP_FRAMES;
        int captureFrames = BenchmarkRecorder.DEFAULT_CAPTURE_FRAMES;
        try {
            if (args.length >= 4) {
                warmupFrames = Integer.parseInt(args[3]);
            }
            if (args.length == 5) {
                captureFrames = Integer.parseInt(args[4]);
            }
            BenchmarkRecorder.start(args[2], warmupFrames, captureFrames);
            sender.sendMessage(new TextComponentString("Voxtavium benchmark armed: " + args[2]
                    + ", " + warmupFrames + " warmup frames, " + captureFrames + " capture frames"));
        } catch (NumberFormatException exception) {
            sender.sendMessage(new TextComponentString("Warmup and capture frame counts must be whole numbers"));
        } catch (IllegalArgumentException | IllegalStateException exception) {
            sender.sendMessage(new TextComponentString(exception.getMessage()));
        }
    }

    private static void handleBlock(ICommandSender sender, String[] args) {
        if (args.length == 1) {
            IBlockState state = getTargetedBlockState();
            if (state == null) {
                sender.sendMessage(new TextComponentString("Look at a block or liquid, or provide its registry ID"));
                return;
            }

            toggleBlock(sender, state.getBlock().getRegistryName());
            return;
        }

        if ("list".equals(args[1])) {
            List<String> disabled = BlockRenderToggle.disabledIds();
            sender.sendMessage(new TextComponentString(disabled.isEmpty()
                    ? "No block types are disabled"
                    : "Disabled block types: " + String.join(", ", disabled)));
            return;
        }

        if ("clear".equals(args[1])) {
            int count = BlockRenderToggle.clear();
            if (count > 0) {
                BenchmarkRecorder.markToggleChange();
            }
            reloadRenderer();
            sender.sendMessage(new TextComponentString("Re-enabled " + count + " block type(s)"));
            return;
        }

        ResourceLocation id = parseId(sender, args[1], "block");
        if (id == null) {
            return;
        }

        if (!ForgeRegistries.BLOCKS.containsKey(id)) {
            sender.sendMessage(new TextComponentString("Unknown block registry ID: " + id));
            return;
        }

        toggleBlock(sender, id);
    }

    private static void handleTileEntity(ICommandSender sender, String[] args) {
        if (args.length == 1) {
            TileEntity tileEntity = getTargetedTileEntity();
            if (tileEntity == null) {
                sender.sendMessage(new TextComponentString("Look at a tile entity or provide its registry ID"));
                return;
            }

            toggleTileEntity(sender, TileEntity.getKey(tileEntity.getClass()));
            return;
        }

        if ("list".equals(args[1])) {
            List<String> disabled = TileEntityRenderToggle.disabledIds();
            sender.sendMessage(new TextComponentString(disabled.isEmpty()
                    ? "No tile entity types are disabled"
                    : "Disabled tile entity types: " + String.join(", ", disabled)));
            return;
        }

        if ("clear".equals(args[1])) {
            int count = TileEntityRenderToggle.clear();
            if (count > 0) {
                BenchmarkRecorder.markToggleChange();
            }
            reloadRenderer();
            sender.sendMessage(new TextComponentString("Re-enabled " + count + " tile entity type(s)"));
            return;
        }

        ResourceLocation id = parseId(sender, args[1], "tile entity");
        if (id != null) {
            toggleTileEntity(sender, id);
        }
    }

    @Nullable
    private static ResourceLocation parseId(ICommandSender sender, String value, String type) {
        try {
            return new ResourceLocation(value);
        } catch (RuntimeException exception) {
            sender.sendMessage(new TextComponentString("Invalid " + type + " registry ID: " + value));
            return null;
        }
    }

    @Nullable
    private static IBlockState getTargetedBlockState() {
        Minecraft client = Minecraft.getMinecraft();
        if (client.world == null || client.player == null || client.playerController == null) {
            return null;
        }

        Vec3d start = client.player.getPositionEyes(1.0F);
        Vec3d end = start.add(client.player.getLook(1.0F).scale(client.playerController.getBlockReachDistance()));
        RayTraceResult hit = client.world.rayTraceBlocks(start, end, true, false, false);
        if (hit == null || hit.typeOfHit != RayTraceResult.Type.BLOCK) {
            return null;
        }

        return client.world.getBlockState(hit.getBlockPos());
    }

    @Nullable
    private static TileEntity getTargetedTileEntity() {
        Minecraft client = Minecraft.getMinecraft();
        RayTraceResult hit = client.objectMouseOver;
        if (client.world == null || hit == null || hit.typeOfHit != RayTraceResult.Type.BLOCK) {
            return null;
        }
        return client.world.getTileEntity(hit.getBlockPos());
    }

    private static void toggleBlock(ICommandSender sender, @Nullable ResourceLocation id) {
        if (id == null) {
            sender.sendMessage(new TextComponentString("The targeted block has no registry ID"));
            return;
        }

        boolean disabled = BlockRenderToggle.toggle(id);
        BenchmarkRecorder.markToggleChange();
        reloadRenderer();
        sender.sendMessage(new TextComponentString((disabled ? "Disabled " : "Enabled ") + "block rendering for " + id));
    }

    private static void toggleTileEntity(ICommandSender sender, @Nullable ResourceLocation id) {
        if (id == null) {
            sender.sendMessage(new TextComponentString("The targeted tile entity has no registry ID"));
            return;
        }

        boolean disabled = TileEntityRenderToggle.toggle(id);
        BenchmarkRecorder.markToggleChange();
        reloadRenderer();
        sender.sendMessage(new TextComponentString((disabled ? "Disabled " : "Enabled ") + "tile entity rendering for " + id));
    }

    private static void reloadRenderer() {
        Minecraft client = Minecraft.getMinecraft();
        if (client.renderGlobal != null) {
            client.renderGlobal.loadRenderers();
        }
    }
}
