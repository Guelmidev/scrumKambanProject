package com.agileorganizer.chat;

import com.agileorganizer.team.TeamMember;
import com.agileorganizer.user.User;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MentionParser {

    private static final Pattern MENTION_PATTERN = Pattern.compile("@([\\p{L}0-9._-]{2,64})");

    private MentionParser() {
    }

    public static List<User> resolveMentionedUsers(String content, List<TeamMember> teamMembers, UUID excludeUserId) {
        if (content == null || content.isBlank() || teamMembers == null || teamMembers.isEmpty()) {
            return List.of();
        }
        Set<String> tokens = new HashSet<>();
        Matcher matcher = MENTION_PATTERN.matcher(content);
        while (matcher.find()) {
            String token = matcher.group(1).replaceAll("\\.+$", "");
            if (token.length() >= 2) {
                tokens.add(normalize(token));
            }
        }
        if (tokens.isEmpty()) {
            return List.of();
        }

        Map<UUID, User> matched = new LinkedHashMap<>();
        for (TeamMember member : teamMembers) {
            User u = member.getUser();
            if (excludeUserId != null && excludeUserId.equals(u.getId())) {
                continue;
            }
            if (matchesAnyToken(u, tokens)) {
                matched.put(u.getId(), u);
            }
        }
        return new ArrayList<>(matched.values());
    }

    private static boolean matchesAnyToken(User user, Set<String> tokens) {
        if (user.getGithubUsername() != null && !user.getGithubUsername().isBlank()) {
            if (tokens.contains(normalize(user.getGithubUsername()))) return true;
        }
        if (user.getEmail() != null && user.getEmail().contains("@")) {
            String prefix = user.getEmail().substring(0, user.getEmail().indexOf('@'));
            if (tokens.contains(normalize(prefix))) return true;
        }
        if (user.getName() != null && !user.getName().isBlank()) {
            String fullNorm = normalize(user.getName().replaceAll("\\s+", "."));
            if (tokens.contains(fullNorm)) return true;
            String compact = normalize(user.getName().replaceAll("\\s+", ""));
            if (tokens.contains(compact)) return true;
            String first = user.getName().trim().split("\\s+")[0];
            if (first.length() >= 2 && tokens.contains(normalize(first))) return true;
        }
        return false;
    }

    private static String normalize(String s) {
        String nfd = Normalizer.normalize(s.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return nfd.replaceAll("\\p{M}+", "");
    }
}
