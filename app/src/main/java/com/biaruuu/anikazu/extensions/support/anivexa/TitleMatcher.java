package com.biaruuu.anikazu.extensions.support.anivexa;

import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * Finds the right series on a site that has no AniList ids. It is a Java port of the title matching of the Anivexa API:
 * it searches by many variants of the titles, scores the results and then verifies them using the episodes count.
 * That's how we don't get the wrong season.
 */
final class TitleMatcher {
	private static final Set<String> STOP_WORDS = Set.of(
			"a", "an", "and", "of", "the", "to", "in", "on", "for", "no", "wa",
			"season", "part", "stage", "cour", "chapter", "chapters", "episode",
			"episodes", "movie", "film", "tv", "ova", "ona", "special", "specials",
			"final", "finale", "arc");

	private static final List<String> EXPLICIT = List.of("season", "part", "stage", "cour");
	private static final String TOKEN = "(\\d+(?:st|nd|rd|th)?|one|first|two|second|three|third|four|fourth|five|fifth|six|sixth|seven|seventh|eight|eighth|nine|ninth|ten|tenth|[ivxlcdm]+)";
	private static final Map<String, Integer> ORDINALS = Map.ofEntries(
			Map.entry("one", 1), Map.entry("first", 1), Map.entry("two", 2), Map.entry("second", 2),
			Map.entry("three", 3), Map.entry("third", 3), Map.entry("four", 4), Map.entry("fourth", 4),
			Map.entry("five", 5), Map.entry("fifth", 5), Map.entry("six", 6), Map.entry("sixth", 6),
			Map.entry("seven", 7), Map.entry("seventh", 7), Map.entry("eight", 8), Map.entry("eighth", 8),
			Map.entry("nine", 9), Map.entry("ninth", 9), Map.entry("ten", 10), Map.entry("tenth", 10));

	/** A single episode as listed by a site. Numbers are the site's own. */
	record Row(int number, String title, String key, boolean hasSub, boolean hasDub) {}

	static final class Candidate {
		final String slug;
		final String text;
		@Nullable final String extra;
		double score, identity, finalScore;
		boolean markerMissing, ambiguous;
		List<Row> episodes;
		boolean offsetMode;

		Candidate(String slug, String text, @Nullable String extra) {
			this.slug = slug;
			this.text = text;
			this.extra = extra;
		}
	}

	interface Search { List<Candidate> run(String query) throws Exception; }
	interface Scrape { List<Row> run(Candidate candidate) throws Exception; }

	// ------------------------------------------------------------------ text helpers

	static String titleText(@Nullable String value) {
		if(value == null) return "";

		return Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFKD)
				.replaceAll("\\p{M}+", "")
				.replaceAll("[^\\p{L}\\p{N}]+", " ")
				.trim();
	}

	private static String norm(@Nullable String value) {
		return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}

	private static String stripAudioVariant(@Nullable String value) {
		return value == null ? "" : value.replaceAll("(?i)\\s+(?:english\\s+)?(?:subbed|dubbed|sub|dub)$", "").trim();
	}

	private static double dice(String left, String right) {
		if(left.equals(right)) return 1;
		if(left.length() < 2 || right.length() < 2) return 0;

		var bigrams = new HashMap<String, Integer>();

		for(int i = 0; i < left.length() - 1; i++) {
			bigrams.merge(left.substring(i, i + 2), 1, Integer::sum);
		}

		int hits = 0;

		for(int i = 0; i < right.length() - 1; i++) {
			var pair = right.substring(i, i + 2);
			var count = bigrams.getOrDefault(pair, 0);

			if(count > 0) {
				hits++;
				bigrams.put(pair, count - 1);
			}
		}

		return (2.0 * hits) / (left.length() + right.length() - 2);
	}

	private static double asciiDice(String a, String b) {
		return dice(norm(a), norm(b));
	}

	private static double unicodeDice(String a, String b) {
		return dice(titleText(a).replace(" ", ""), titleText(b).replace(" ", ""));
	}

	@Nullable
	private static String markerNumber(@Nullable String value) {
		if(value == null) return null;
		var raw = value.toLowerCase(Locale.ROOT);

		var ordinal = ORDINALS.get(raw);
		if(ordinal != null) return String.valueOf(ordinal);

		var token = raw.replaceAll("(?:st|nd|rd|th)$", "");
		if(token.matches("\\d+")) {
			try { return String.valueOf(Integer.parseInt(token)); } catch(NumberFormatException e) { return null; }
		}

		ordinal = ORDINALS.get(token);
		if(ordinal != null) return String.valueOf(ordinal);

		var roman = romanValue(token);
		return (roman > 0 && roman <= 20) ? String.valueOf(roman) : null;
	}

	private static int romanValue(String value) {
		var roman = value.toUpperCase(Locale.ROOT);
		if(roman.isEmpty() || !roman.matches("M{0,3}(CM|CD|D?C{0,3})(XC|XL|L?X{0,3})(IX|IV|V?I{0,3})")) return 0;

		var values = Map.of('I', 1, 'V', 5, 'X', 10, 'L', 50, 'C', 100, 'D', 500, 'M', 1000);
		int total = 0;

		for(int i = 0; i < roman.length(); i++) {
			int current = values.get(roman.charAt(i));
			int next = i + 1 < roman.length() ? values.get(roman.charAt(i + 1)) : 0;
			total += current < next ? -current : current;
		}

		return total;
	}

	private static Set<String> titleWords(String value) {
		var words = titleText(stripAudioVariant(value)).split("\\s+");
		var result = new LinkedHashSet<String>();

		for(int i = 0; i < words.length; i++) {
			var word = words[i];
			if(word.length() <= 1 || STOP_WORDS.contains(word) || word.matches("\\d+(?:st|nd|rd|th)?")) continue;

			var near = (i > 0 && EXPLICIT.contains(words[i - 1])) || (i + 1 < words.length && EXPLICIT.contains(words[i + 1]));
			if(near && markerNumber(word) != null) continue;

			result.add(word);
		}

		return result;
	}

	/**
	 * Detects things like a season, part or a movie in a title.
	 * @return Marker name to its values
	 */
	static Map<String, Set<String>> markers(String value) {
		var text = titleText(value);
		var result = new HashMap<String, Set<String>>();

		for(var marker : EXPLICIT) {
			var values = new HashSet<String>();

			for(var pattern : new String[]{ "\\b" + marker + "\\s*" + TOKEN + "\\b", "\\b" + TOKEN + "\\s*" + marker + "\\b" }) {
				var matcher = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE).matcher(text);

				while(matcher.find()) {
					var number = markerNumber(matcher.group(1));
					if(number != null) values.add(number);
				}
			}

			if(!values.isEmpty()) result.put(marker, values);
		}

		var compact = text.replace(" ", "");
		var finals = new HashSet<String>();
		var finalMatcher = Pattern.compile("final(season|chapters?|part|arc)").matcher(compact);

		while(finalMatcher.find()) {
			finals.add(finalMatcher.group(1).startsWith("chapter") ? "chapters" : finalMatcher.group(1));
		}

		if(!finals.isEmpty()) result.put("final", finals);
		if(compact.matches(".*(movie|film|gekijouban).*")) result.put("format", Set.of("movie"));

		var type = Pattern.compile("\\b(ova|ona|special)\\b").matcher(text);
		if(type.find()) result.put("format", Set.of(type.group(1)));

		var parts = text.split("\\s+");
		var ending = parts.length > 0 ? parts[parts.length - 1] : "";
		String endingValue = null;

		var digits = Pattern.compile("^(\\d{1,2})(?:st|nd|rd|th)?$").matcher(ending);
		var sNumber = Pattern.compile("(?:^|\\s)s(\\d{1,2})$").matcher(text);

		if(digits.find()) endingValue = String.valueOf(Integer.parseInt(digits.group(1)));
		else if(sNumber.find()) endingValue = String.valueOf(Integer.parseInt(sNumber.group(1)));
		else if(ending.matches("(?i)[ivxlcdm]+")) endingValue = markerNumber(ending);

		if(endingValue != null) {
			var marked = false;

			for(var marker : EXPLICIT) {
				var values = result.get(marker);
				if(values != null && values.contains(endingValue)) marked = true;
			}

			if(!marked) result.put("numbered", new HashSet<>(Set.of(endingValue)));
		}

		var movieNumber = Pattern.compile("(?:movie|film)(\\d+)").matcher(compact);

		while(movieNumber.find()) {
			result.computeIfAbsent("numbered", k -> new HashSet<>()).add(movieNumber.group(1));
		}

		return result;
	}

	private static Set<String> explicitValues(Map<String, Set<String>> markers) {
		var result = new HashSet<String>();
		for(var marker : EXPLICIT) if(markers.containsKey(marker)) result.addAll(markers.get(marker));
		return result;
	}

	private static boolean intersects(@Nullable Set<String> a, @Nullable Set<String> b) {
		if(a == null || b == null) return false;
		for(var item : a) if(b.contains(item)) return true;
		return false;
	}

	// ------------------------------------------------------------------ scoring

	/**
	 * How confident we are that the candidate is exactly the same title. Penalizes a wrong or a missing season.
	 */
	static double identityScore(Collection<String> titles, Collection<String> candidates) {
		double best = 0;

		for(var title : titles) {
			if(title == null || title.isBlank()) continue;

			var targetMarkers = markers(title);
			var queryWords = titleWords(title);

			for(var candidate : candidates) {
				if(candidate == null || candidate.isBlank()) continue;

				var candidateWords = titleWords(candidate);
				var coreTitle = queryWords.isEmpty() ? title : String.join(" ", queryWords);
				var coreCandidate = candidateWords.isEmpty() ? candidate : String.join(" ", candidateWords);
				var lexical = unicodeDice(coreTitle, coreCandidate);

				if((queryWords.isEmpty() || candidateWords.isEmpty()) && lexical < 0.86) continue;

				var candidateMarkers = markers(candidate);
				var targetNumbered = targetMarkers.get("numbered");
				var candidateNumbered = candidateMarkers.get("numbered");
				var targetExplicit = explicitValues(targetMarkers);
				var candidateExplicit = explicitValues(candidateMarkers);
				var numberedMatchesCandidate = targetNumbered != null && intersects(targetNumbered, candidateExplicit);
				var numberedMatchesTarget = candidateNumbered != null && intersects(candidateNumbered, targetExplicit);

				var conflict = false;
				double penalty = 0;

				for(var entry : targetMarkers.entrySet()) {
					var marker = entry.getKey();
					var queryValues = entry.getValue();
					var candidateValues = candidateMarkers.get(marker);

					if(candidateValues == null && (marker.equals("part") || marker.equals("cour"))) {
						candidateValues = candidateMarkers.get(marker.equals("part") ? "cour" : "part");
					}

					if(EXPLICIT.contains(marker) && candidateValues == null && candidateNumbered != null
							&& intersects(queryValues, candidateNumbered)) continue;

					if(marker.equals("numbered") && candidateValues == null && numberedMatchesCandidate) continue;

					if(candidateValues != null && !intersects(queryValues, candidateValues)) {
						conflict = true;
						break;
					}

					if(candidateValues == null && !(marker.equals("season") && candidateMarkers.containsKey("final"))) {
						penalty += EXPLICIT.contains(marker) ? 0.22 : 0.16;
					}
				}

				if(conflict) continue;

				for(var entry : candidateMarkers.entrySet()) {
					var marker = entry.getKey();

					if(EXPLICIT.contains(marker) && !targetMarkers.containsKey(marker)
							&& targetNumbered != null && intersects(entry.getValue(), targetNumbered)) continue;

					if(marker.equals("numbered") && !targetMarkers.containsKey(marker) && numberedMatchesTarget) continue;

					if(!targetMarkers.containsKey(marker)) penalty += EXPLICIT.contains(marker) ? 0.18 : 0.12;
				}

				penalty = Math.min(0.48, penalty);

				int shared = 0;
				for(var word : queryWords) if(candidateWords.contains(word)) shared++;

				var coverage = (!queryWords.isEmpty() && !candidateWords.isEmpty())
						? Math.min((double) shared / queryWords.size(), (double) shared / candidateWords.size())
						: lexical;

				if(Math.min(queryWords.size(), candidateWords.size()) < 3) {
					if(lexical < 0.76) continue;
				} else if(coverage < 0.5) {
					continue;
				}

				best = Math.max(best, Math.max(0, lexical * 0.7 + coverage * 0.3 - penalty));
			}
		}

		return best;
	}

	private static double titleScore(String query, String candidate, String slug) {
		var cleanQuery = stripAudioVariant(query);
		var cleanCandidate = stripAudioVariant(candidate);
		var cleanSlug = stripAudioVariant(slug.replace('-', ' '));
		var base = Math.max(asciiDice(cleanQuery, cleanCandidate), asciiDice(cleanQuery, cleanSlug));

		var queryNum = firstNumber(norm(cleanQuery));
		var slugNum = firstNumber(norm(cleanSlug));

		if(!queryNum.isEmpty() && !slugNum.isEmpty() && !queryNum.equals(slugNum)) return base * 0.65;
		if(!queryNum.isEmpty() && slugNum.isEmpty()) return base * 0.65;

		if(queryNum.isEmpty() && !slugNum.isEmpty()) {
			try {
				var n = Integer.parseInt(slugNum);
				if(n > 1 && n < 1900) return base * (1 - 0.06 * (n - 1));
			} catch(NumberFormatException ignored) {}
		}

		var isMovieQuery = Pattern.compile("\\b(movie|film|the movie)\\b", Pattern.CASE_INSENSITIVE).matcher(cleanQuery).find();
		var isMovieMatch = Pattern.compile("\\b(movie|film)\\b", Pattern.CASE_INSENSITIVE).matcher(cleanCandidate).find()
				|| cleanSlug.matches(".*(movie|film).*");

		if(isMovieQuery && !isMovieMatch) return base * 0.4;

		return norm(cleanSlug).length() > norm(cleanQuery).length() * 1.6 + 4 ? base * 0.8 : base;
	}

	private static String firstNumber(String value) {
		var matcher = Pattern.compile("\\d+").matcher(value);
		return matcher.find() ? matcher.group() : "";
	}

	// ------------------------------------------------------------------ searching

	static List<String> buildQueries(List<String> titles, int limit) {
		var queries = new LinkedHashMap<String, String>();
		var unique = new ArrayList<String>(new LinkedHashSet<>(titles));
		if(unique.size() > 12) unique = new ArrayList<>(unique.subList(0, 12));

		for(var title : unique) add(queries, title);

		for(var title : unique.subList(0, Math.min(8, unique.size()))) {
			for(var pattern : new String[]{ "\\bseason\\s*" + TOKEN + "\\b", "\\b" + TOKEN + "\\s+season\\b" }) {
				var matcher = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE).matcher(title);

				while(matcher.find()) {
					var number = markerNumber(matcher.group(1));
					if(number == null) continue;

					var base = title.replace(matcher.group(), " ").replaceAll("\\s+", " ").trim();
					if(base.isEmpty()) continue;

					add(queries, base + " Season " + number);
					add(queries, base + " " + ordinal(number) + " Season");
				}
			}

			var part = Pattern.compile("\\bpart\\s*" + TOKEN + "\\b", Pattern.CASE_INSENSITIVE).matcher(title);

			while(part.find()) {
				var number = markerNumber(part.group(1));
				if(number == null) continue;

				var base = title.replace(part.group(), " ").replaceAll("\\s+", " ").trim();
				if(base.isEmpty()) continue;

				add(queries, base + " Part " + number);
				add(queries, base + " " + ordinal(number) + " Cour");
			}
		}

		for(var title : unique.subList(0, Math.min(4, unique.size()))) {
			add(queries, title.replaceAll("[^\\p{L}\\p{N}]+", " "));

			var words = title.trim().split("\\s+");
			if(words.length > 4) add(queries, String.join(" ", java.util.Arrays.copyOfRange(words, 0, 4)));
			if(words.length > 3) add(queries, String.join(" ", java.util.Arrays.copyOfRange(words, 0, 3)));

			for(var segment : title.split("[:–—|]")) {
				if(segment.trim().length() >= 4) add(queries, segment.trim());
			}

			add(queries, title
					.replaceAll("(?i)\\b(?:season|part|cour|stage|chapter|episode)\\s*(?:\\d+|one|two|three|four|five|final)?\\b", " ")
					.replaceAll("(?i)\\b\\d+(?:st|nd|rd|th)\\b", " ")
					.replaceAll("(?i)\\bthe\\s+final\\s+chapters?\\b", " ")
					.replaceAll("\\s+", " ").trim());
		}

		var result = new ArrayList<>(queries.values());
		return result.size() > limit ? result.subList(0, limit) : result;
	}

	private static void add(Map<String, String> queries, @Nullable String value) {
		if(value == null) return;
		var query = value.replaceAll("\\s+", " ").trim();
		if(query.length() >= 3) queries.put(query.toLowerCase(Locale.ROOT), query);
	}

	private static String ordinal(String number) {
		return switch(number) {
			case "1" -> "1st";
			case "2" -> "2nd";
			case "3" -> "3rd";
			default -> number + "th";
		};
	}

	/**
	 * Searches a site using many title variants and returns the best looking candidates.
	 */
	static List<Candidate> findTop(List<String> titles, Search search, int count) throws Exception {
		var all = new LinkedHashMap<String, Candidate>();
		var pool = Executors.newFixedThreadPool(4);

		try {
			var tasks = new ArrayList<Callable<List<Candidate>>>();

			for(var query : buildQueries(titles, 14)) {
				tasks.add(() -> {
					try { return search.run(query); } catch(Exception e) { return new ArrayList<>(); }
				});
			}

			for(var future : pool.invokeAll(tasks)) {
				List<Candidate> results;

				try { results = future.get(); } catch(Exception e) { continue; }

				for(var result : results) {
					var current = all.get(result.slug);
					if(current == null || result.text.length() > current.text.length()) all.put(result.slug, result);
				}
			}
		} finally {
			pool.shutdownNow();
		}

		var scored = new ArrayList<Candidate>();

		for(var candidate : all.values()) {
			var candidateTitles = List.of(candidate.text, candidate.slug.replace('-', ' '));
			double best = 0;

			for(var title : titles) best = Math.max(best, titleScore(title, candidate.text, candidate.slug));

			var identity = identityScore(titles, candidateTitles);

			var expected = new HashSet<String>();
			for(var title : titles) expected.addAll(explicitValues(markers(title)));

			var found = new HashSet<String>();
			for(var title : candidateTitles) found.addAll(explicitValues(markers(title)));

			var evidence = expected.isEmpty() || intersects(expected, found);

			if(identity >= 0.6 && best >= 0.5) {
				candidate.identity = identity;
				candidate.markerMissing = !evidence;
				candidate.score = best * 0.65 + identity * 0.35;
				scored.add(candidate);
			}
		}

		scored.sort(Comparator.comparingDouble((Candidate c) -> c.score).reversed());
		return scored.size() > count ? scored.subList(0, count) : scored;
	}

	/**
	 * Opens every candidate and picks the one which episodes fit the title best.
	 * @param expected The total episodes count of the title, 0 when unknown
	 * @param offset The episodes count of all the prequels
	 * @return null if nothing looks right
	 */
	@Nullable
	static Candidate select(List<Candidate> candidates, Scrape scrape, int expected, String status, int offset, double minScore) throws Exception {
		var pool = Executors.newFixedThreadPool(4);

		try {
			var tasks = new ArrayList<Callable<Candidate>>();

			for(var candidate : candidates) {
				tasks.add(() -> {
					try { candidate.episodes = scrape.run(candidate); } catch(Exception e) { candidate.episodes = null; }
					return candidate;
				});
			}

			var viable = new ArrayList<Candidate>();

			for(var future : pool.invokeAll(tasks)) {
				var candidate = future.get();
				if(candidate.episodes == null || candidate.episodes.isEmpty()) continue;

				int localHits = 0, offsetHits = 0;

				for(var row : candidate.episodes) {
					if(expected > 0 ? (row.number() >= 1 && row.number() <= expected) : true) localHits++;
					if(expected > 0 && offset > 0 && row.number() > offset && row.number() <= offset + expected) offsetHits++;
				}

				candidate.offsetMode = offsetHits > localHits || (offsetHits > 0 && offsetHits == localHits && candidate.markerMissing);

				var offsetCoverage = expected > 0 && offset > 0 && offsetHits >= Math.ceil(expected * 0.8);
				var strongTitle = candidate.identity >= 0.9;
				candidate.ambiguous = candidate.markerMissing && !strongTitle && !offsetCoverage;

				int hits = Math.max(localHits, offsetHits);
				double countScore = 1;

				if(expected >= 6) {
					var needed = "FINISHED".equals(status) ? Math.ceil(expected * 0.9) : 1;
					countScore = hits >= needed ? 1 : hits / needed;
				}

				candidate.finalScore = candidate.score * 0.7 + countScore * 0.3;

				if(!candidate.ambiguous && candidate.finalScore >= minScore) viable.add(candidate);
			}

			viable.sort(Comparator.comparingDouble((Candidate c) -> c.finalScore).reversed());
			return viable.isEmpty() ? null : viable.get(0);
		} finally {
			pool.shutdownNow();
		}
	}
}
