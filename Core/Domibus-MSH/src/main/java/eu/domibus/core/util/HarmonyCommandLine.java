package eu.domibus.core.util;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The parsed command line of the mains that run outside a server context. Each tool declares the
 * options that take a value and the bare flags it accepts, and everything else is refused before
 * the tool reads anything. No escaping and no expansion: the values are URLs, users, paths and
 * certificate subjects, and secrets travel through the environment, never through arguments.
 *
 * <p>A refusal names a token only when it has the shape of an option name. Any other token is
 * reported by its position, so an argument that may be a secret is never echoed. A token of
 * option shape is never taken as the value of the option before it, and an empty argument is a
 * value like any other.
 */
public final class HarmonyCommandLine {

    private static final Pattern OPTION_NAME = Pattern.compile("--[a-z]+(-[a-z]+)*");

    private final Map<String, String> values;
    private final Set<String> flags;

    private HarmonyCommandLine(Map<String, String> values, Set<String> flags) {
        this.values = values;
        this.flags = flags;
    }

    /**
     * @param args         the arguments as the process received them
     * @param valueOptions the options that take the next argument as their value
     * @param flagOptions  the options that stand alone
     * @throws IllegalArgumentException for an option the tool did not declare, a repeated option,
     *                                  an option without its value and an argument that is no option
     */
    public static HarmonyCommandLine parse(String[] args, Set<String> valueOptions, Set<String> flagOptions) {
        Map<String, String> values = new HashMap<>();
        Set<String> flags = new HashSet<>();
        for (int index = 0; index < args.length; index++) {
            String token = args[index];
            if (!isOptionName(token)) {
                throw new IllegalArgumentException("Unexpected argument at position " + (index + 1));
            }
            boolean flag = flagOptions.contains(token);
            if (!flag && !valueOptions.contains(token)) {
                throw new IllegalArgumentException("Unknown option [" + token + "]");
            }
            if (values.containsKey(token) || flags.contains(token)) {
                throw new IllegalArgumentException("Option [" + token + "] is given twice");
            }
            if (flag) {
                flags.add(token);
                continue;
            }
            if (index + 1 == args.length || isOptionName(args[index + 1])) {
                throw new IllegalArgumentException("Option [" + token + "] needs a value");
            }
            index++;
            values.put(token, args[index]);
        }
        return new HarmonyCommandLine(values, flags);
    }

    private static boolean isOptionName(String token) {
        return OPTION_NAME.matcher(token).matches();
    }

    /** The value of an {@code --option value} pair, or null when absent. */
    public String value(String option) {
        return values.get(option);
    }

    /** Whether the bare {@code --flag} was passed. */
    public boolean has(String flag) {
        return flags.contains(flag);
    }
}
