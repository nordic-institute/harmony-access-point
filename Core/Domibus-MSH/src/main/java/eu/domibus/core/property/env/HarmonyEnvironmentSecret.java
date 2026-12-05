package eu.domibus.core.property.env;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.UnaryOperator;

/**
 * One secret read out of the resolved environment: the value of the variable, else the content of
 * the file its {@code _FILE} companion names, else absent.
 *
 * <p>A secret reaches this process either as a value or as a pointer, and the pipeline never turns
 * one into the other: the operator's own pointer travels as it arrived, and material the platform
 * generated is published as a pointer to the custody file that already holds it. Opening the file
 * is therefore the consumer's job. The application readers share this implementation, while
 * the independently loaded Tomcat reader keeps its own copy of the protocol.
 *
 * <p>The bare name always wins, so a deployment that delivers values keeps its behaviour on every
 * channel. Every trailing line terminator is stripped and interior ones are kept, so a file of
 * terminators alone reads as the empty password. A declared pointer that cannot be read refuses
 * loudly instead of degrading into an absent secret, which would surface much later as an
 * authentication failure.
 *
 * <p>Both copies must stay identical.
 */
public final class HarmonyEnvironmentSecret {

    public static final String FILE_POINTER_SUFFIX = "_FILE";

    private final UnaryOperator<String> environmentLookup;

    public HarmonyEnvironmentSecret(UnaryOperator<String> environmentLookup) {
        this.environmentLookup = environmentLookup;
    }

    public String read(String variableName) {
        String value = environmentLookup.apply(variableName);
        if (value != null) {
            return value;
        }
        String companion = companionName(variableName);
        String pointer = environmentLookup.apply(companion);
        if (pointer == null) {
            return null;
        }
        try {
            return stripTrailingLineTerminators(Files.readString(Path.of(pointer), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException readFailure) {
            throw new IllegalStateException("The file [" + pointer + "] declared by " + companion
                    + " cannot be read. A declared pointer must resolve", readFailure);
        }
    }

    public static String companionName(String variableName) {
        return variableName + FILE_POINTER_SUFFIX;
    }

    public static String variableName(String name) {
        return name.endsWith(FILE_POINTER_SUFFIX)
                ? name.substring(0, name.length() - FILE_POINTER_SUFFIX.length()) : name;
    }

    public static String stripTrailingLineTerminators(String content) {
        int end = content.length();
        while (end > 0 && (content.charAt(end - 1) == '\n' || content.charAt(end - 1) == '\r')) {
            end--;
        }
        return content.substring(0, end);
    }
}
