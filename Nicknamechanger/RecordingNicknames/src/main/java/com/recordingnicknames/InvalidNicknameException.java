package com.recordingnicknames;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.util.ArrayList;
import java.util.List;

/** A nickname failed validation; carries the config message key and placeholders. */
public final class InvalidNicknameException extends Exception {

    private static final long serialVersionUID = 1L;

    private final String messageKey;
    private final transient TagResolver[] resolvers;

    public InvalidNicknameException(String messageKey, String... placeholderPairs) {
        super(messageKey, null, false, false);
        this.messageKey = messageKey;
        List<TagResolver> list = new ArrayList<>();
        for (int i = 0; i + 1 < placeholderPairs.length; i += 2) {
            list.add(Placeholder.unparsed(placeholderPairs[i], placeholderPairs[i + 1]));
        }
        this.resolvers = list.toArray(new TagResolver[0]);
    }

    public String messageKey() {
        return messageKey;
    }

    public TagResolver[] resolvers() {
        return resolvers.clone();
    }
}
