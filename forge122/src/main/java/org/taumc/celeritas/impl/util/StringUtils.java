package org.taumc.celeritas.impl.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

public class StringUtils {
    /* Voxtavium additions: LGPL-3.0-only. */
    private static boolean withinOneEdit(String query, String candidate) {
        int queryLength = query.length();
        int candidateLength = candidate.length();
        if (Math.abs(queryLength - candidateLength) > 1) return false;
        int i = 0, j = 0;
        boolean edited = false;
        while (i < queryLength && j < candidateLength) {
            if (query.charAt(i) == candidate.charAt(j)) {
                i++;
                j++;
            } else {
                if (edited) return false;
                edited = true;
                if (queryLength >= candidateLength) i++;
                if (candidateLength >= queryLength) j++;
            }
        }
        return !edited || i == queryLength && j == candidateLength;
    }

    public static <T> List<T> fuzzySearch(Iterable<T> options, String userInput, Function<T, String> toStringFn) {
        List<T> result = new ArrayList<>();
        String[] targetWords = userInput.trim().toLowerCase(Locale.ROOT).split("\\s+");

        for (T option : options) {
            String[] sentenceWords = toStringFn.apply(option).toLowerCase(Locale.ROOT).split("\\s+");

            boolean containsAllWords = true;
            for (String word : targetWords) {
                boolean containsWord = false;
                for (String sentenceWord : sentenceWords) {
                    if (sentenceWord.startsWith(word)
                            || word.length() >= 5 && withinOneEdit(word, sentenceWord)) {
                        containsWord = true;
                        break;
                    }
                }
                if (!containsWord) {
                    containsAllWords = false;
                    break;
                }
            }
            if (containsAllWords) {
                result.add(option);
            }
        }

        return result;
    }
}
