package com.geomaster.core.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure scoring for the retrieval eval (artifacts T2, REQ-8): cosine ranking, a BM25 stand-in for the
 * full-text side, Reciprocal Rank Fusion (k = 60, as ADR-0008) and recall@k / MRR over labelled
 * queries. The production hybrid retriever (T5) uses Postgres full text instead of BM25, so the
 * hybrid numbers here approximate it; the vector numbers are exact for a model.
 */
final class RetrievalScorer {

    static final int RRF_K = 60;
    private static final Pattern WORD = Pattern.compile("\\p{L}[\\p{L}\\p{N}]+");

    record Doc(String id, String locale, String text, float[] vector) {}

    record Query(String id, String locale, String filter, String text, Set<String> relevant, float[] vector) {}

    record Scores(double recallAt8, double recallAt3, double mrr) {}

    private RetrievalScorer() {
    }

    static double cosine(float[] a, float[] b) {
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return na == 0 || nb == 0 ? 0 : dot / Math.sqrt(na * nb);
    }

    /** Doc ids by cosine similarity, best first, within {@code filter} (null = every locale). */
    static List<String> vectorRank(Query q, List<Doc> docs) {
        return candidates(q, docs).stream()
                .sorted(Comparator.comparingDouble((Doc d) -> -cosine(q.vector(), d.vector())).thenComparing(Doc::id))
                .map(Doc::id).toList();
    }

    /** Doc ids by BM25 (k1 1.2, b 0.75), matching docs only, best first. */
    static List<String> lexicalRank(Query q, List<Doc> docs) {
        List<Doc> pool = candidates(q, docs);
        Map<String, List<String>> tokens = new HashMap<>();
        Map<String, Integer> df = new HashMap<>();
        double avg = 0;
        for (Doc d : pool) {
            List<String> t = tokens(d.text());
            tokens.put(d.id(), t);
            avg += t.size();
            t.stream().distinct().forEach(w -> df.merge(w, 1, Integer::sum));
        }
        avg = pool.isEmpty() ? 1 : avg / pool.size();
        Map<String, Double> score = new LinkedHashMap<>();
        List<String> terms = tokens(q.text()).stream().distinct().toList();
        for (Doc d : pool) {
            List<String> t = tokens.get(d.id());
            double s = 0;
            for (String w : terms) {
                long tf = t.stream().filter(w::equals).count();
                if (tf > 0) {
                    double idf = Math.log(1 + (pool.size() - df.get(w) + 0.5) / (df.get(w) + 0.5));
                    s += idf * tf * 2.2 / (tf + 1.2 * (0.25 + 0.75 * t.size() / avg));
                }
            }
            if (s > 0) {
                score.put(d.id(), s);
            }
        }
        return score.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
                .map(Map.Entry::getKey).toList();
    }

    /** Reciprocal Rank Fusion of ranked lists: score = Σ 1 / (k + rank). */
    static List<String> rrf(List<List<String>> rankings) {
        Map<String, Double> score = new HashMap<>();
        for (List<String> ranking : rankings) {
            for (int i = 0; i < ranking.size(); i++) {
                score.merge(ranking.get(i), 1.0 / (RRF_K + i + 1), Double::sum);
            }
        }
        return score.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
                .map(Map.Entry::getKey).toList();
    }

    static double recall(List<String> ranked, Set<String> relevant, int k) {
        long hits = ranked.stream().limit(k).filter(relevant::contains).count();
        return relevant.isEmpty() ? 0 : (double) hits / relevant.size();
    }

    static double reciprocalRank(List<String> ranked, Set<String> relevant) {
        for (int i = 0; i < ranked.size(); i++) {
            if (relevant.contains(ranked.get(i))) {
                return 1.0 / (i + 1);
            }
        }
        return 0;
    }

    /** Mean recall@8, recall@3 and MRR of {@code rank} over {@code queries}. */
    static Scores score(List<Query> queries, java.util.function.Function<Query, List<String>> rank) {
        double r8 = 0, r3 = 0, mrr = 0;
        for (Query q : queries) {
            List<String> ranked = rank.apply(q);
            r8 += recall(ranked, q.relevant(), 8);
            r3 += recall(ranked, q.relevant(), 3);
            mrr += reciprocalRank(ranked, q.relevant());
        }
        int n = Math.max(1, queries.size());
        return new Scores(r8 / n, r3 / n, mrr / n);
    }

    private static List<Doc> candidates(Query q, List<Doc> docs) {
        return docs.stream().filter(d -> q.filter() == null || q.filter().equals(d.locale())).toList();
    }

    private static List<String> tokens(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }
}
