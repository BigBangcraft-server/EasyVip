package br.com.pedrodalben.easyvip.platform;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.luckperms.api.node.types.PermissionNode;
import net.luckperms.api.node.types.InheritanceNode;
import net.minecraft.server.level.ServerPlayer;

import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public final class LuckPermsWrapper {

    private LuckPermsWrapper() {
    }

    public static boolean hasPermission(ServerPlayer player, String permission) {
        try {
            LuckPerms api = LuckPermsProvider.get();
            User user = api.getUserManager().getUser(player.getUUID());
            if (user != null) {
                return user.getCachedData().getPermissionData().checkPermission(permission).asBoolean();
            }
        } catch (Throwable t) {
            // Safe fallback
        }
        return false;
    }

    public static void setPermission(ServerPlayer player, String permission, boolean value) {
        try {
            LuckPerms api = LuckPermsProvider.get();
            User user = api.getUserManager().getUser(player.getUUID());
            if (user != null) {
                Node node = PermissionNode.builder(permission).value(value).build();
                if (value) {
                    user.data().add(node);
                } else {
                    user.data().remove(node);
                }
                api.getUserManager().saveUser(user);
            }
        } catch (Throwable t) {
            // Safe fallback
        }
    }

    public static void setGroup(ServerPlayer player, String group, boolean value) {
        try {
            LuckPerms api = LuckPermsProvider.get();
            User user = api.getUserManager().getUser(player.getUUID());
            if (user != null) {
                InheritanceNode node = InheritanceNode.builder(group).value(value).build();
                if (value) {
                    user.data().add(node);
                } else {
                    user.data().remove(node);
                }
                api.getUserManager().saveUser(user);
            }
        } catch (Throwable t) {
            // Safe fallback
        }
    }

    public static void syncVipGroups(UUID uuid, Set<String> active, Set<String> removed) {
        if (active.isEmpty() && removed.isEmpty()) return;
        try {
            var manager = LuckPermsProvider.get().getUserManager();
            Consumer<User> sync = user -> {
                for (String group : removed) user.data().remove(InheritanceNode.builder(group).build());
                for (String group : active) user.data().add(InheritanceNode.builder(group).build());
            };
            User user = manager.getUser(uuid);
            if (user == null) {
                manager.modifyUser(uuid, sync).exceptionally(error -> {
                    System.err.println("[EasyVip] LuckPerms group sync failed for " + uuid);
                    return null;
                });
            } else {
                var before = Set.copyOf(user.data().toCollection());
                sync.accept(user);
                if (!before.equals(Set.copyOf(user.data().toCollection()))) manager.saveUser(user).exceptionally(error -> {
                    System.err.println("[EasyVip] LuckPerms group save failed for " + uuid);
                    return null;
                });
            }
        } catch (IllegalStateException error) {
            System.err.println("[EasyVip] LuckPerms provider is not available");
        }
    }

    public static boolean createGroup(String groupName) {
        try {
            LuckPerms api = LuckPermsProvider.get();
            var groupManager = api.getGroupManager();

            if (groupManager.loadGroup(groupName).get().isPresent()) {
                return true;
            }

            Group group = groupManager.createAndLoadGroup(groupName).get();
            groupManager.saveGroup(group).get();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
