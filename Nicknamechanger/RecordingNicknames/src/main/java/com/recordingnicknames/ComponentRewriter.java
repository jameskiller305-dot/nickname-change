package com.recordingnicknames;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.TranslationArgument;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Replaces real player names in a component tree, including translation arguments, with nickname components.
 * Replaced name components lose their click and hover events. All names are swapped in a single pass.
 */
final class ComponentRewriter {

    private ComponentRewriter() {
    }

    static Component replace(Component component, Map<String, Component> namesToNicknames) {
        List<Component> children = new ArrayList<>(component.children().size());
        for (Component child : component.children()) {
            children.add(replace(child, namesToNicknames));
        }

        if (component instanceof TextComponent text) {
            Component nickname = namesToNicknames.get(text.content());
            if (nickname != null) {
                Component swapped = nickname;
                for (Component child : children) {
                    swapped = swapped.append(child);
                }
                return swapped;
            }
        }

        Component rebuilt = component.children(children);
        if (rebuilt instanceof TranslatableComponent translatable) {
            List<Component> arguments = new ArrayList<>();
            for (TranslationArgument argument : translatable.arguments()) {
                Object value = argument.value();
                if (value instanceof Component argumentComponent) {
                    arguments.add(replace(argumentComponent, namesToNicknames));
                } else {
                    arguments.add(argument.asComponent());
                }
            }
            rebuilt = translatable.arguments(arguments);
        }
        return rebuilt;
    }
}
