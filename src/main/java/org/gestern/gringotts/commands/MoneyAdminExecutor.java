package org.gestern.gringotts.commands;

import com.google.common.collect.Lists;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.gestern.gringotts.Configuration;
import org.gestern.gringotts.Language;
import org.gestern.gringotts.api.Account;
import org.gestern.gringotts.api.TransactionResult;
import org.gestern.gringotts.currency.Denomination;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Admin commands for managing ingame aspects.
 */
public class MoneyAdminExecutor extends GringottsAbstractExecutor {
    private static final List<String> commands = Arrays.asList("balance", "add", "remove");

    @Override
    public boolean onCommand(CommandSender sender,
                             Command cmd,
                             String commandLabel,
                             String[] args) {
        testPermission(sender, cmd, "gringotts.admin");

        if (args.length < 2) {
            return false;
        }

        switch (args[0].toLowerCase()) {
            case "balance":
            case "bal":
            case "b": {
                if (args.length > 2) {
                    return false;
                }

                String targetAccount = args[1];
                Account target = eco.getAccount(targetAccount);

                if (!target.exists()) {
                    sendInvalidAccountMessage(sender, targetAccount);
                    return false;
                }

                String formattedBalance = eco.currency().format(target.balance());
                String senderMessage = Language.LANG.moneyadmin_b
                        .replace(TAG_BALANCE, formattedBalance)
                        .replace(TAG_PLAYER, targetAccount);

                sender.sendMessage(senderMessage);
                return true;
            }

            case "add": {
                if (args.length != 3) {
                    return false;
                }

                String targetAccount = args[1];
                Account target = eco.getAccount(targetAccount);

                if (!target.exists()) {
                    sendInvalidAccountMessage(sender, targetAccount);
                    return false;
                }

                double amount;
                try {
                    amount = Double.parseDouble(args[2]);
                } catch (NumberFormatException e) {
                    return false;
                }

                String formattedAmount = eco.currency().format(amount);

                double beforeBalance = target.balance();
                TransactionResult added = target.add(amount);

                if (added == TransactionResult.INSUFFICIENT_SPACE) {
                    double afterBalance = target.balance();

                    long amountCents = Configuration.CONF.getCurrency().getCentValue(amount);
                    long beforeCents = Configuration.CONF.getCurrency().getCentValue(beforeBalance);
                    long afterCents = Configuration.CONF.getCurrency().getCentValue(afterBalance);

                    long actuallyAdded = Math.max(0L, afterCents - beforeCents);
                    long remaining = amountCents - actuallyAdded;

                    if (remaining > 0 &&
                            dropRemainingAtPlayer(targetAccount, target, remaining)) {
                        added = TransactionResult.SUCCESS;
                    }
                }

                if (added == TransactionResult.SUCCESS) {
                    String senderMessage = Language.LANG.moneyadmin_add_sender
                            .replace(TAG_VALUE, formattedAmount)
                            .replace(TAG_PLAYER, targetAccount);

                    sender.sendMessage(senderMessage);

                    String targetMessage = Language.LANG.moneyadmin_add_target
                            .replace(TAG_VALUE, formattedAmount);

                    target.message(targetMessage);
                } else {
                    String errorMessage = Language.LANG.moneyadmin_add_error
                            .replace(TAG_VALUE, targetAccount)
                            .replace(TAG_PLAYER, targetAccount);

                    sender.sendMessage(errorMessage);
                }

                return true;
            }

            case "remove":
            case "rm": {
                if (args.length != 3) {
                    return false;
                }

                String targetAccount = args[1];
                Account target = eco.getAccount(targetAccount);

                if (!target.exists()) {
                    sendInvalidAccountMessage(sender, targetAccount);
                    return false;
                }

                double amount;
                try {
                    amount = Double.parseDouble(args[2]);
                } catch (NumberFormatException e) {
                    return false;
                }

                String formattedAmount = eco.currency().format(amount);
                TransactionResult removed = target.remove(amount);

                if (removed == TransactionResult.SUCCESS) {
                    String senderMessage = Language.LANG.moneyadmin_rm_sender
                            .replace(TAG_VALUE, formattedAmount)
                            .replace(TAG_PLAYER, targetAccount);

                    sender.sendMessage(senderMessage);

                    String targetMessage = Language.LANG.moneyadmin_rm_target
                            .replace(TAG_VALUE, formattedAmount);

                    target.message(targetMessage);
                } else {
                    String errorMessage = Language.LANG.moneyadmin_rm_error
                            .replace(TAG_VALUE, formattedAmount)
                            .replace(TAG_PLAYER, targetAccount);

                    sender.sendMessage(errorMessage);
                }

                return true;
            }
        }

        return false;
    }

    private boolean dropRemainingAtPlayer(String targetAccount,
                                          Account target,
                                          long remainingCents) {

        Player player = null;

        if (targetAccount != null && !targetAccount.isBlank()) {
            player = Bukkit.getPlayerExact(targetAccount);
            if (player == null) {
                player = Bukkit.getPlayer(targetAccount);
            }
        }

        if (player == null) {
            try {
                UUID uuid = UUID.fromString(target.id());
                player = Bukkit.getPlayer(uuid);
            } catch (IllegalArgumentException ignored) {
            }
        }

        if (player == null) {
            return false;
        }

        long remaining = remainingCents;
        if (remaining <= 0) {
            return true;
        }

        for (Denomination denomination :
                Configuration.CONF.getCurrency().getDenominations()) {

            long value = denomination.getValue();
            if (value <= 0 || value > remaining) continue;
            if (denomination.getKey().type == null) continue;

            ItemStack base = new ItemStack(denomination.getKey().type);
            int max = base.getMaxStackSize();

            long count = remaining / value;
            while (count > 0) {
                int stackAmount = (int) Math.min(count, (long) max);

                ItemStack drop = base.clone();
                drop.setAmount(stackAmount);

                player.getWorld().dropItem(player.getLocation(), drop);

                count -= stackAmount;
                remaining -= (long) stackAmount * value;
            }
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender,
                                      Command command,
                                      String alias,
                                      String[] args) {

        if (!testPermission(sender, "gringotts.admin")) {
            return Lists.newArrayList();
        }

        String cmd = args[0].toLowerCase();

        switch (args.length) {
            case 1:
                return commands.stream()
                        .filter(com -> startsWithIgnoreCase(com, args[0]))
                        .collect(Collectors.toList());

            case 2:
                switch (cmd) {
                    case "b":
                    case "bal":
                    case "balance":
                    case "add":
                    case "remove":
                    case "rm":
                        return suggestAccounts(args[1]);
                }
                break;
        }

        return Lists.newArrayList();
    }
}