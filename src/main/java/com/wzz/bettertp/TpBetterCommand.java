package com.wzz.bettertp;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.Coordinates;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.Collections;

public class TpBetterCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // 创建可重用的命令结构
        ArgumentBuilder<CommandSourceStack, ?> commandStructure =
                // /<命令> <玩家>
                Commands.argument("target", EntityArgument.entity())
                        .executes(context -> teleportToEntity(
                                context.getSource(),
                                Collections.singleton(context.getSource().getEntityOrException()),
                                EntityArgument.getEntity(context, "target")
                        ))
                        // /<命令> <目标玩家> <被传送的玩家>
                        .then(Commands.argument("targets", EntityArgument.entities())
                                .then(Commands.argument("destination", EntityArgument.entity())
                                        .executes(context -> teleportToEntity(
                                                context.getSource(),
                                                EntityArgument.getEntities(context, "targets"),
                                                EntityArgument.getEntity(context, "destination")
                                        ))
                                )
                                // /<命令> <被传送的玩家> <x> <y> <z>
                                .then(Commands.argument("location", Vec3Argument.vec3())
                                        .executes(context -> teleportToPos(
                                                context.getSource(),
                                                EntityArgument.getEntities(context, "targets"),
                                                Vec3Argument.getCoordinates(context, "location")
                                        ))
                                )
                        )
                        // /<命令> <x> <y> <z>
                        .then(Commands.argument("destination", Vec3Argument.vec3())
                                .executes(context -> teleportToPos(
                                        context.getSource(),
                                        Collections.singleton(context.getSource().getEntityOrException()),
                                        Vec3Argument.getCoordinates(context, "destination")
                                ))
                        );
        dispatcher.register(Commands.literal("tpbetter").requires(source -> source.hasPermission(2)).then(commandStructure));
        dispatcher.register(Commands.literal("btp").requires(source -> source.hasPermission(2)).then(commandStructure));
    }

    private static int teleportToEntity(CommandSourceStack source, Collection<? extends Entity> targets, Entity destination) throws CommandSyntaxException {
        ServerLevel level = destination.level() instanceof ServerLevel ? (ServerLevel) destination.level() : null;
        if (level == null) {
            source.sendFailure(Component.translatable("command.bettertp.fail.level"));
            return 0;
        }

        Vec3 targetPos = findSafePosition(level, destination.position());

        for (Entity entity : targets) {
            if (entity instanceof ServerPlayer player) {
                player.teleportTo(level, targetPos.x, targetPos.y, targetPos.z, player.getYRot(), player.getXRot());
                source.sendSuccess(() -> Component.translatable("command.bettertp.success.entity",
                        player.getName().getString(), destination.getName().getString()), true);
            }
        }
        return targets.size();
    }

    private static int teleportToPos(CommandSourceStack source, Collection<? extends Entity> targets, Coordinates coords) throws CommandSyntaxException {
        Vec3 destPos = coords.getPosition(source);
        ServerLevel level = source.getLevel();

        Vec3 safePos = findSafePosition(level, destPos);

        for (Entity entity : targets) {
            if (entity instanceof ServerPlayer player) {
                player.teleportTo(level, safePos.x, safePos.y, safePos.z, player.getYRot(), player.getXRot());
                source.sendSuccess(() -> Component.translatable("command.bettertp.success.position",
                        player.getName().getString(), safePos.x, safePos.y, safePos.z), true);
            }
        }
        return targets.size();
    }

    /**
     * 寻找安全的传送位置
     * 1. 避免卡在方块中
     * 2. 寻找地表（避免传送到矿洞）
     */
    private static Vec3 findSafePosition(ServerLevel level, Vec3 targetPos) {
        BlockPos blockPos = BlockPos.containing(targetPos);
        
        // 首先尝试向上寻找地表
        BlockPos surfacePos = findSurface(level, blockPos);
        
        // 然后在该位置找一个安全的站立点
        BlockPos safePos = findSafeStandingPosition(level, surfacePos);
        
        return new Vec3(safePos.getX() + 0.5, safePos.getY(), safePos.getZ() + 0.5);
    }

    /**
     * 寻找地表位置（避免传送到矿洞）
     */
    private static BlockPos findSurface(ServerLevel level, BlockPos startPos) {
        int maxHeight = level.getMaxBuildHeight();
        int minHeight = level.getMinBuildHeight();
        
        // 从目标位置开始向上搜索
        BlockPos currentPos = startPos;
        
        // 如果当前位置在地下，向上寻找地表
        boolean foundSky = false;
        for (int y = currentPos.getY(); y < maxHeight; y++) {
            BlockPos checkPos = new BlockPos(currentPos.getX(), y, currentPos.getZ());
            
            // 检查是否能看到天空（确保不在矿洞中）
            if (level.canSeeSky(checkPos)) {
                foundSky = true;
                // 找到能看到天空的位置后，向下找第一个固体方块
                for (int downY = y; downY > minHeight; downY--) {
                    BlockPos groundPos = new BlockPos(currentPos.getX(), downY, currentPos.getZ());
                    if (isValidGround(level, groundPos)) {
                        return groundPos.above(); // 返回地面上方一格
                    }
                }
                break;
            }
        }
        
        // 如果没找到地表，返回原始位置
        return startPos;
    }

    /**
     * 寻找安全的站立位置（两格高的空间，下方有固体方块）
     */
    private static BlockPos findSafeStandingPosition(ServerLevel level, BlockPos startPos) {
        // 首先检查起始位置
        if (isSafeStandingPosition(level, startPos)) {
            return startPos;
        }
        
        // 向上搜索（最多10格）
        for (int i = 1; i <= 10; i++) {
            BlockPos upPos = startPos.above(i);
            if (isSafeStandingPosition(level, upPos)) {
                return upPos;
            }
        }
        
        // 向下搜索（最多10格）
        for (int i = 1; i <= 10; i++) {
            BlockPos downPos = startPos.below(i);
            if (isSafeStandingPosition(level, downPos)) {
                return downPos;
            }
        }
        
        // 如果都找不到，返回原位置（总比传送失败好）
        return startPos;
    }

    /**
     * 检查该位置是否适合站立
     * 需要：下方是固体方块，当前和上方都是空气或非固体方块
     */
    private static boolean isSafeStandingPosition(ServerLevel level, BlockPos pos) {
        BlockPos groundPos = pos.below();
        BlockPos headPos = pos.above();
        
        // 下方必须是固体方块
        if (!isValidGround(level, groundPos)) {
            return false;
        }
        
        // 脚部和头部位置必须是可通过的
        return isPassable(level, pos) && isPassable(level, headPos);
    }

    /**
     * 检查是否是有效的地面方块
     */
    private static boolean isValidGround(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        // 检查是否是固体方块且不是岩浆
        return state.isSolid() && !state.liquid();
    }

    /**
     * 检查该位置是否可通过（空气或非固体方块）
     */
    private static boolean isPassable(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        // 空气或非固体方块（如草、花等）都可通过
        return state.isAir() || !state.isSolid();
    }
}
