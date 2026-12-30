package dev.envoy.module.team;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class HypixelParty {
    private static final String NAME = "[A-Za-z0-9_]{1,16}";
    private static final Pattern PLAYER = Pattern.compile(NAME);
    private static final Pattern RANK = Pattern.compile("\\[[^\\[\\]\\r\\n]{1,32}]\\s*");
    private static final Pattern JOIN_PARTY = Pattern.compile("^You have joined (" + NAME + ")'s? party!$");
    private static final Pattern JOIN_MEMBER = Pattern.compile("^(" + NAME + ") joined the party\\.$");
    private static final Pattern LEAVE_MEMBER = Pattern.compile("^(" + NAME + ") (?:has left the party\\.|has been removed from the party\\.|was removed from your party because they disconnected\\.?)$");
    private static final Pattern PARTY_FINDER = Pattern.compile("^Party Finder > (" + NAME + ") joined the [A-Za-z ]+ group!.*$");
    private static final Pattern DISBANDED_BY = Pattern.compile("^" + NAME + " has disbanded the party!$");

    private final Set<String> names = new HashSet<>();

    void clear() { names.clear(); }

    boolean isEmpty() { return names.isEmpty(); }

    boolean contains(String name) { return names.contains(name.toLowerCase(Locale.ROOT)); }

    /**
     * Whether this is a reply to a query for the party list, which can be kept out of the chat.
     */
    boolean accept(String text, String ownName) {
        String line = RANK.matcher(text).replaceAll("").trim();
        if (line.startsWith("You are not currently in a party")) {
            clear();
            return true;
        }
        if (line.equals("You left the party.") || line.startsWith("You have been kicked from the party")
                || line.startsWith("The party was disbanded") || DISBANDED_BY.matcher(line).matches()) {
            clear();
            return false;
        }
        if (line.startsWith("Party Leader: ")) {
            clear();
            addList(line.substring("Party Leader: ".length()), ownName);
            return true;
        }
        if (line.startsWith("Party Moderators: ") || line.startsWith("Party Members: ")) {
            addList(line.substring(line.indexOf(':') + 1), ownName);
            return true;
        }
        if (line.startsWith("You'll be partying with: ")) {
            addList(line.substring("You'll be partying with: ".length()), ownName);
            return false;
        }
        Matcher joinedParty = JOIN_PARTY.matcher(line);
        if (joinedParty.matches()) {
            clear();
            add(joinedParty.group(1), ownName);
            return false;
        }
        Matcher joinedMember = JOIN_MEMBER.matcher(line);
        if (joinedMember.matches()) add(joinedMember.group(1), ownName);
        Matcher found = PARTY_FINDER.matcher(line);
        if (found.matches()) add(found.group(1), ownName);
        Matcher left = LEAVE_MEMBER.matcher(line);
        if (left.matches()) {
            String name = left.group(1);
            if (name.equalsIgnoreCase(ownName)) clear();
            else names.remove(name.toLowerCase(Locale.ROOT));
        }
        return false;
    }

    private void addList(String text, String ownName) {
        for (String name : text.split("[\\s,\\u25CF]+")) {
            if (PLAYER.matcher(name).matches()) add(name, ownName);
        }
    }

    private void add(String name, String ownName) {
        if (!name.equalsIgnoreCase(ownName)) names.add(name.toLowerCase(Locale.ROOT));
    }
}
