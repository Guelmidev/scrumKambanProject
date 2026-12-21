package com.agileorganizer;

import com.agileorganizer.github.CommitLinkStatus;
import com.agileorganizer.github.CommitMatcherService;
import com.agileorganizer.github.GitHubHmacVerifier;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.ItemStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CommitMatcherUnitTest {

    private final CommitMatcherService matcher = new CommitMatcherService();
    private final GitHubHmacVerifier hmacVerifier = new GitHubHmacVerifier();

    @Test
    void normalizeStripsConventionalCommitPrefixesDiacriticsAndStopwords() {
        Set<String> tokens1 = matcher.normalize("fix(auth): validación en el formulario de login con Google!");
        assertThat(tokens1).containsExactlyInAnyOrder("validacion", "formulario", "login", "google");

        Set<String> tokens2 = matcher.normalize("feat!: añadir integración para the API and refactor de código");
        assertThat(tokens2).containsExactlyInAnyOrder("anadir", "integracion", "api", "refactor", "codigo");

        Set<String> tokens3 = matcher.normalize("refactor(ui): un de la en a");
        assertThat(tokens3).isEmpty();
    }

    @Test
    void computeScoreFollowsExactFormulaAndHandlesZeroDenominator() {
        assertThat(matcher.computeScore(Set.of("login"), Set.of(), Set.of())).isEqualTo(0.0);
        assertThat(matcher.computeScore(Set.of(), Set.of("login"), Set.of("auth"))).isEqualTo(0.0);

        // |C ∩ T| = 1 ("login"), |C ∩ K| = 1 ("login"), |T| = 3, |K| = 1
        // score = (1 + 2*1) / (3 + 2*1) = 3 / 5 = 0.6
        double score = matcher.computeScore(
                Set.of("validacion", "formulario", "login"),
                Set.of("implementar", "login", "google"),
                Set.of("login")
        );
        assertThat(score).isCloseTo(0.6, within(1e-6));
    }

    @Test
    void explicitItemKeyMatchesWithScoreOneIncludingDoneItem() {
        BacklogItem doneItem = buildItem("PRJ-12", "Tarea ya terminada", ItemStatus.DONE, List.of());
        BacklogItem activeItem = buildItem("PRJ-13", "Otra tarea", ItemStatus.IN_PROGRESS, List.of("otra"));

        CommitMatcherService.MatchResult result = matcher.match(
                "docs: actualizar referencia histórica para prj-12",
                List.of(doneItem, activeItem),
                List.of(activeItem)
        );

        assertThat(result.isMatched()).isTrue();
        assertThat(result.explicitKeyMatch()).isTrue();
        assertThat(result.status()).isEqualTo(CommitLinkStatus.LINKED);
        assertThat(result.matchScore()).isEqualByComparingTo(new BigDecimal("1.000"));
        assertThat(result.matchedItem()).isEqualTo(doneItem);
    }

    @Test
    void explicitItemKeyDoesNotMatchSubstringOfLongerKey() {
        BacklogItem item1 = buildItem("PRJ-1", "Primera", ItemStatus.TODO, List.of());
        BacklogItem item12 = buildItem("PRJ-12", "Doceava", ItemStatus.TODO, List.of());

        CommitMatcherService.MatchResult result = matcher.match(
                "fix: ajuste menor PRJ-12",
                List.of(item1, item12),
                List.of(item1, item12)
        );

        assertThat(result.matchedItem()).isEqualTo(item12);
    }

    @Test
    void highConfidenceAndMarginReturnsLinked() {
        BacklogItem target = buildItem("PRJ-1", "Implementar login con Google", ItemStatus.IN_PROGRESS, List.of("login"));
        BacklogItem unrelated = buildItem("PRJ-2", "Configurar pipeline Docker", ItemStatus.TODO, List.of("docker"));

        CommitMatcherService.MatchResult result = matcher.match(
                "fix: validacion en formulario de login",
                List.of(target, unrelated),
                List.of(target, unrelated)
        );

        assertThat(result.status()).isEqualTo(CommitLinkStatus.LINKED);
        assertThat(result.matchedItem()).isEqualTo(target);
        assertThat(result.matchScore()).isEqualByComparingTo(new BigDecimal("0.600"));
    }

    @Test
    void ambiguousScoresBetweenTwoTasksReturnSuggested() {
        BacklogItem taskA = buildItem("PRJ-1", "Validar formulario de registro", ItemStatus.IN_PROGRESS, List.of("formulario"));
        BacklogItem taskB = buildItem("PRJ-2", "Validar formulario de perfil", ItemStatus.TODO, List.of("formulario"));

        CommitMatcherService.MatchResult result = matcher.match(
                "fix: corregir validacion del formulario",
                List.of(taskA, taskB),
                List.of(taskA, taskB)
        );

        assertThat(result.status()).isEqualTo(CommitLinkStatus.SUGGESTED);
        assertThat(result.isMatched()).isTrue();
    }

    @Test
    void twoKeywordHitsWithSufficientMarginCanBeLinkedEvenBelowPointFour() {
        BacklogItem target = buildItem(
                "PRJ-1",
                "Titulo largo con muchas palabras distintas para bajar promedio general",
                ItemStatus.IN_PROGRESS,
                List.of("oauth", "token", "refresh", "cookie")
        );

        // |C ∩ T| = 0, |C ∩ K| = 2 ("oauth", "token") -> |T| = 8 (stopwords "con","para" removed), |K| = 4
        // denom = 8 + 2*4 = 16, score = 4/16 = 0.250
        // Since k1 >= 2 and s1 - s2 (0.250 - 0) >= 0.15 => LINKED
        CommitMatcherService.MatchResult result = matcher.match(
                "fix: renovar oauth token",
                List.of(target),
                List.of(target)
        );

        assertThat(result.status()).isEqualTo(CommitLinkStatus.LINKED);
        assertThat(result.matchScore()).isEqualByComparingTo(new BigDecimal("0.250"));
    }

    @Test
    void lowScoreReturnsIgnored() {
        BacklogItem target = buildItem("PRJ-1", "Exportar reporte mensual PDF", ItemStatus.IN_PROGRESS, List.of("pdf"));

        CommitMatcherService.MatchResult result = matcher.match(
                "chore: actualizar readme de instalacion",
                List.of(target),
                List.of(target)
        );

        assertThat(result.status()).isEqualTo(CommitLinkStatus.IGNORED);
        assertThat(result.isMatched()).isFalse();
    }

    @Test
    void hmacVerifierValidatesExactSignatureAndRejectsInvalidInputs() {
        byte[] body = "{\"ref\":\"refs/heads/main\"}".getBytes(StandardCharsets.UTF_8);
        String secret = "top-secret-123";
        String validSig = hmacVerifier.sign(body, secret);

        assertThat(hmacVerifier.verify(body, secret, validSig)).isTrue();
        assertThat(hmacVerifier.verify(body, secret, "sha256=deadbeef")).isFalse();
        assertThat(hmacVerifier.verify(body, secret, null)).isFalse();
        assertThat(hmacVerifier.verify(body, secret, "")).isFalse();
        assertThat(hmacVerifier.verify(body, "", validSig)).isFalse();
        assertThat(hmacVerifier.verify(body, null, validSig)).isFalse();
    }

    private BacklogItem buildItem(String key, String title, ItemStatus status, List<String> keywords) {
        BacklogItem item = new BacklogItem();
        item.setId(UUID.randomUUID());
        item.setItemKey(key);
        item.setTitle(title);
        item.setStatus(status);
        item.setKeywords(keywords);
        return item;
    }
}
