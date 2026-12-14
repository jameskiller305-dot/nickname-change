package com.recordingnicknames;

import net.kyori.adventure.text.Component;

/** A nickname: stored text, text without colour codes, and the component to display. */
public record Nickname(String raw, String plain, Component component) {
}
