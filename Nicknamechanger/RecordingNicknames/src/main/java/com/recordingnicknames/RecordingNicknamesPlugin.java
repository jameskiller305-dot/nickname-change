package com.recordingnicknames;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class RecordingNicknamesPlugin extends JavaPlugin {

    private volatile NicknameSettings settings;
    private Messages messages;
    private NicknameManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.settings = NicknameSettings.load(this);
        this.messages = new Messages(this);
        this.manager = new NicknameManager(this);

        PluginCommand command = getCommand("nickname");
        if (command == null) {
            getLogger().severe("The 'nickname' command is missing from plugin.yml; disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        NicknameCommand handler = new NicknameCommand(this);
        command.setExecutor(handler);
        command.setTabCompleter(handler);

        getServer().getPluginManager().registerEvents(new NicknameListener(this), this);
        manager.start();
        getLogger().info("RecordingNicknames enabled.");
    }

    @Override
    public void onDisable() {
        if (manager != null) {
            manager.shutdown();
        }
    }

    public void reload() {
        reloadConfig();
        this.settings = NicknameSettings.load(this);
        manager.reapplyAll();
    }

    public NicknameSettings settings() {
        return settings;
    }

    Messages messages() {
        return messages;
    }

    public NicknameManager manager() {
        return manager;
    }
}
