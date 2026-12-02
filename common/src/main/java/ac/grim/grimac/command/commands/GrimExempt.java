package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.platform.api.command.PlayerSelector;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.incendo.cloud.parser.standard.DoubleParser;
import org.incendo.cloud.parser.standard.StringParser;
import org.jetbrains.annotations.NotNull;

/**
 * CherryCraft: {@code /grim exempt <player> <seconds> [reason]}.
 * Gives a player a short window where Grim won't flag or set them back. Meant to be run by the
 * console from MythicMobs skills, CCDungeons, CherryItems command effects etc. whenever a plugin
 * moves a player in a way the client can't predict. 0 seconds clears the window.
 */
public class GrimExempt implements BuildableCommand {

    private static final double MAX_SECONDS = 30;

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("exempt", Description.of("Briefly exempt a player from checks (server-driven movement)"))
                        .permission("grim.cherryexempt")
                        .required("target", arguments.singlePlayerSelectorParser())
                        .required("seconds", DoubleParser.doubleParser(0, MAX_SECONDS))
                        .optional("reason", StringParser.greedyStringParser())
                        .handler(this::handle)
        );
    }

    private void handle(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        PlayerSelector selector = context.get("target");
        double seconds = context.get("seconds");
        String reason = context.getOrDefault("reason", "command");

        var target = selector.getSinglePlayer();
        GrimPlayer grimPlayer = target == null ? null
                : GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(target.getUniqueId());
        if (grimPlayer == null) {
            sender.sendMessage(MessageUtil.getParsedComponent(sender, "player-not-found", "%prefix% &cPlayer is exempt or offline!"));
            return;
        }

        if (seconds <= 0) {
            grimPlayer.cherryExemptUntil = 0;
            grimPlayer.cherryExemptHold = false;
        } else {
            grimPlayer.cherryExempt((long) (seconds * 1000), reason);
        }
        if (!sender.isConsole()) {
            sender.sendMessage(net.kyori.adventure.text.Component.text("Grim exempt " + target.getName() + " for " + seconds + "s", net.kyori.adventure.text.format.NamedTextColor.GRAY));
        }
    }
}
