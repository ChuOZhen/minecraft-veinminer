package com.xsdc.miner.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.xsdc.miner.Miner;
import com.xsdc.miner.config.MinerConfigManager;
import com.xsdc.miner.config.MinerConfigManager.ActiveConfig;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

public final class MinerCommands {
	private MinerCommands() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("miner")
				.requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
				.executes(context -> {
					context.getSource().sendFailure(Component.translatable("commands.miner.usage"));
					return 0;
				})
				.then(Commands.literal("reload")
						.executes(MinerCommands::reload)));
	}

	private static int reload(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		try {
			ActiveConfig active = MinerConfigManager.reload();
			int tags = active.whitelist().tagCount();
			int blocks = active.whitelist().blockCount();
			int excluded = active.whitelist().excludedCount();
			source.sendSuccess(
					() -> Component.translatable("commands.miner.reload.success", tags, blocks, excluded),
					false);
			return 1;
		} catch (Exception e) {
			Miner.LOGGER.error("Failed to reload Miner config", e);
			String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
			source.sendFailure(Component.translatable("commands.miner.reload.failure", message));
			return 0;
		}
	}
}
