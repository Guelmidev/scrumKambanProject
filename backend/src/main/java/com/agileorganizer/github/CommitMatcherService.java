package com.agileorganizer.github;

import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.ItemStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class CommitMatcherService {

    private static final Pattern CONVENTIONAL_COMMIT_PREFIX = Pattern.compile(
            "^(?:feat|fix|refactor|chore|docs|test|style|perf|build|ci|revert)(?:\\([^)]*\\))?!?:\\s*",
            Pattern.CASE_INSENSITIVE | Pattern.MULTILINE
    );

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^a-z0-9]+");

    private static final Set<String> STOPWORDS = Set.of(
            // Spanish
            "el", "la", "los", "las", "de", "del", "para", "con", "por", "en",
            "un", "una", "unos", "unas", "sobre", "desde", "hasta", "entre", "hacia",
            "sin", "bajo", "tras", "ante", "contra", "como", "pero", "mas", "que",
            "cual", "cuales", "quien", "quienes", "este", "esta", "estos", "estas",
            "ese", "esa", "esos", "esas", "todo", "toda", "todos", "todas",
            "otro", "otra", "otros", "otras", "sus", "nos", "les", "muy", "tambien",
            "solo", "donde", "cuando", "porque", "aunque", "mientras", "despues",
            "antes", "durante",
            // English
            "the", "and", "for", "with", "from", "this", "that", "into", "onto",
            "over", "under", "about", "above", "below", "between", "through", "during",
            "before", "after", "again", "further", "then", "once", "here", "there",
            "when", "where", "why", "how", "all", "any", "both", "each", "few",
            "more", "most", "other", "some", "such", "nor", "not", "only", "own",
            "same", "than", "too", "very", "can", "will", "just", "should", "now",
            "are", "was", "were", "been", "being", "have", "has", "had", "does",
            "did", "doing", "would", "could", "might", "must", "shall", "our", "your",
            "their", "its", "his", "her", "them", "they", "you", "who", "which", "what"
    );

    public Set<String> normalize(String text) {
        if (text == null || text.isBlank()) {
            return Set.of();
        }
        String strippedPrefix = CONVENTIONAL_COMMIT_PREFIX.matcher(text).replaceAll("");
        String lower = strippedPrefix.toLowerCase(Locale.ROOT);
        String nfd = Normalizer.normalize(lower, Normalizer.Form.NFD);
        String noDiacritics = COMBINING_MARKS.matcher(nfd).replaceAll("");

        String[] parts = NON_ALPHANUMERIC.split(noDiacritics);
        Set<String> tokens = new LinkedHashSet<>();
        for (String part : parts) {
            if (part.length() >= 3 && !STOPWORDS.contains(part)) {
                tokens.add(part);
            }
        }
        return tokens;
    }

    public double computeScore(Set<String> commitTokens, Set<String> titleTokens, Set<String> keywordTokens) {
        int denominator = titleTokens.size() + 2 * keywordTokens.size();
        if (denominator == 0 || commitTokens == null || commitTokens.isEmpty()) {
            return 0.0;
        }
        int titleHits = intersectionSize(commitTokens, titleTokens);
        int keywordHits = intersectionSize(commitTokens, keywordTokens);
        return (titleHits + 2.0 * keywordHits) / denominator;
    }

    public MatchResult match(String commitMessage,
                             List<BacklogItem> allProjectItems,
                             List<BacklogItem> authorActiveItems) {
        if (commitMessage == null || commitMessage.isBlank()) {
            return MatchResult.ignored();
        }

        // 1. Explicit item_key fallback (e.g. PRJ-12) across all non-deleted items including DONE
        if (allProjectItems != null) {
            for (BacklogItem item : allProjectItems) {
                String key = item.getItemKey();
                if (key == null || key.isBlank()) {
                    continue;
                }
                Pattern keyPattern = Pattern.compile(
                        "(?<![A-Z0-9])" + Pattern.quote(key.toUpperCase(Locale.ROOT)) + "(?![A-Z0-9])"
                );
                if (keyPattern.matcher(commitMessage.toUpperCase(Locale.ROOT)).find()) {
                    return new MatchResult(
                            item,
                            BigDecimal.ONE.setScale(3, RoundingMode.HALF_UP),
                            CommitLinkStatus.LINKED,
                            true
                    );
                }
            }
        }

        // 2. Deterministic keyword matching across author's active items
        Set<String> commitTokens = normalize(commitMessage);
        if (commitTokens.isEmpty() || authorActiveItems == null || authorActiveItems.isEmpty()) {
            return MatchResult.ignored();
        }

        List<CandidateScore> scored = new ArrayList<>();
        for (BacklogItem item : authorActiveItems) {
            Set<String> titleTokens = normalize(item.getTitle());
            Set<String> keywordTokens = new LinkedHashSet<>();
            if (item.getKeywords() != null) {
                for (String kw : item.getKeywords()) {
                    keywordTokens.addAll(normalize(kw));
                }
            }
            int keywordMatches = intersectionSize(commitTokens, keywordTokens);
            double score = computeScore(commitTokens, titleTokens, keywordTokens);
            scored.add(new CandidateScore(item, score, keywordMatches));
        }

        scored.sort(Comparator
                .comparingDouble(CandidateScore::score).reversed()
                .thenComparing(Comparator.comparingInt(CandidateScore::keywordMatches).reversed())
                .thenComparingInt(c -> statusPriority(c.item().getStatus()))
                .thenComparing(c -> c.item().getItemKey() != null ? c.item().getItemKey() : ""));

        CandidateScore top = scored.get(0);
        double s1 = top.score();
        int k1 = top.keywordMatches();
        double s2 = scored.size() > 1 ? scored.get(1).score() : 0.0;

        BigDecimal formattedScore = toScore(s1);

        if ((s1 >= 0.40 || k1 >= 2) && (s1 - s2 >= 0.15)) {
            return new MatchResult(top.item(), formattedScore, CommitLinkStatus.LINKED, false);
        }
        if (s1 >= 0.20 || k1 >= 2) {
            return new MatchResult(top.item(), formattedScore, CommitLinkStatus.SUGGESTED, false);
        }
        return MatchResult.ignored();
    }

    private int intersectionSize(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (String token : b) {
            if (a.contains(token)) {
                count++;
            }
        }
        return count;
    }

    private int statusPriority(ItemStatus status) {
        if (status == ItemStatus.IN_PROGRESS) {
            return 0;
        }
        if (status == ItemStatus.TODO) {
            return 1;
        }
        if (status == ItemStatus.IN_REVIEW) {
            return 2;
        }
        return 3;
    }

    private BigDecimal toScore(double raw) {
        double clamped = Math.max(0.0, Math.min(1.0, raw));
        return BigDecimal.valueOf(clamped).setScale(3, RoundingMode.HALF_UP);
    }

    private record CandidateScore(BacklogItem item, double score, int keywordMatches) {
    }

    public List<ScoredCandidate> scoreCandidates(String commitMessage, List<BacklogItem> items) {
        Set<String> commitTokens = normalize(commitMessage);
        if (commitTokens.isEmpty() || items == null || items.isEmpty()) {
            return List.of();
        }
        List<ScoredCandidate> scored = new ArrayList<>();
        for (BacklogItem item : items) {
            Set<String> titleTokens = normalize(item.getTitle());
            Set<String> keywordTokens = new LinkedHashSet<>();
            if (item.getKeywords() != null) {
                for (String kw : item.getKeywords()) {
                    keywordTokens.addAll(normalize(kw));
                }
            }
            int keywordMatches = intersectionSize(commitTokens, keywordTokens);
            double score = computeScore(commitTokens, titleTokens, keywordTokens);
            scored.add(new ScoredCandidate(item, toScore(score), keywordMatches, score));
        }
        scored.sort(Comparator
                .comparingDouble(ScoredCandidate::rawScore).reversed()
                .thenComparing(Comparator.comparingInt(ScoredCandidate::keywordMatches).reversed())
                .thenComparingInt(c -> statusPriority(c.item().getStatus()))
                .thenComparing(c -> c.item().getItemKey() != null ? c.item().getItemKey() : ""));
        return scored;
    }

    public record ScoredCandidate(BacklogItem item, BigDecimal score, int keywordMatches, double rawScore) {
    }

    public record MatchResult(
            BacklogItem matchedItem,
            BigDecimal matchScore,
            CommitLinkStatus status,
            boolean explicitKeyMatch
    ) {
        public static MatchResult ignored() {
            return new MatchResult(null, BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP), CommitLinkStatus.IGNORED, false);
        }

        public boolean isMatched() {
            return matchedItem != null && status != CommitLinkStatus.IGNORED;
        }
    }
}
