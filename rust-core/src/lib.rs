//! Native helpers for Anikazu. Everything here is pure and has a Java twin, so the app works without this library.
//!
//! - `rank_streams`: sub before dub, then the resolution tier, then speed.
//! - `season_match`: tells "Show 2nd Season" apart from "Show".

use jni::objects::{JClass, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;

fn tier(height: i64) -> i64 {
    match height {
        h if h >= 2160 => 5,
        h if h >= 1440 => 4,
        h if h >= 1080 => 3,
        h if h >= 720 => 2,
        h if h >= 480 => 1,
        _ => 0,
    }
}

/// `spec` is "audio,height,latencyMs,hls;..." where audio is 0 for sub and 1 for dub.
/// Returns the input indices best first, as "2,0,1". Equal streams keep their input order.
pub fn rank_streams(spec: &str) -> String {
    let mut rows: Vec<(usize, i64, i64, f64)> = Vec::new();

    for (index, row) in spec.split(';').enumerate() {
        let parts: Vec<&str> = row.split(',').collect();
        if parts.len() < 4 {
            continue;
        }
        let audio: i64 = parts[0].trim().parse().unwrap_or(1);
        let height: i64 = parts[1].trim().parse().unwrap_or(0);
        let latency: f64 = parts[2].trim().parse().unwrap_or(1500.0);
        let hls: f64 = if parts[3].trim() == "1" { 3.0 } else { 0.0 };

        let quality = (height.clamp(0, 2160) as f64) / 2160.0 * 60.0;
        let speed = 40.0 * (1.0 - latency.clamp(0.0, 4000.0) / 4000.0);
        rows.push((index, audio, tier(height), quality + speed + hls));
    }

    // Sub first, then the better tier, then the better score. The sort is stable
    rows.sort_by(|a, b| {
        a.1.cmp(&b.1)
            .then(b.2.cmp(&a.2))
            .then(b.3.partial_cmp(&a.3).unwrap_or(std::cmp::Ordering::Equal))
    });

    rows.iter().map(|r| r.0.to_string()).collect::<Vec<_>>().join(",")
}

fn tokens(s: &str) -> Vec<String> {
    s.to_lowercase()
        .split(|c: char| !c.is_alphanumeric())
        .filter(|t| !t.is_empty())
        .map(str::to_string)
        .collect()
}

/// How alike two titles are, 0-100: word overlap (Jaccard), with a boost when one title's
/// words are all inside the other ("Attack on Titan" vs "Attack on Titan Season 2").
pub fn title_similarity(a: &str, b: &str) -> i32 {
    let ta = tokens(a);
    let tb = tokens(b);
    if ta.is_empty() || tb.is_empty() {
        return 0;
    }
    let inter = ta.iter().filter(|t| tb.contains(t)).count();
    let union = ta.len() + tb.iter().filter(|t| !ta.contains(t)).count();
    let jaccard = inter * 100 / union;
    let smaller = ta.len().min(tb.len());
    let contained = if inter == smaller { 85 } else { 0 };
    jaccard.max(contained) as i32
}

/// Instant, offline search over titles already on the device. `titles` holds one anime per
/// line, its names separated by tabs. Returns the line numbers of the best matches, best
/// first, as "3,17,4". Typing a piece of a name ("nar") matches; so do reordered words.
pub fn rank_titles(query: &str, titles: &str, limit: usize) -> String {
    let q = query.trim().to_lowercase();
    if q.is_empty() {
        return String::new();
    }
    let mut scored: Vec<(i32, usize)> = Vec::new();
    for (i, line) in titles.split('\n').enumerate() {
        let mut best = 0;
        for name in line.split('\t') {
            let n = name.to_lowercase();
            if n.is_empty() {
                continue;
            }
            let score = if n.starts_with(&q) {
                100
            } else if n.split(|c: char| !c.is_alphanumeric()).any(|w| w.starts_with(q.as_str())) {
                94
            } else if n.contains(&q) {
                88
            } else {
                title_similarity(&q, &n)
            };
            best = best.max(score);
        }
        if best >= 55 {
            scored.push((best, i));
        }
    }
    scored.sort_by(|a, b| b.0.cmp(&a.0).then(a.1.cmp(&b.1)));
    scored
        .iter()
        .take(limit)
        .map(|(_, i)| i.to_string())
        .collect::<Vec<_>>()
        .join(",")
}

/// Words that carry no identity for a season match.
fn is_filler(t: &str) -> bool {
    matches!(t, "season" | "part" | "cour" | "the" | "no" | "wa" | "ga" | "tv" | "anime" | "dub" | "sub" | "s")
}

/// "2nd" -> "2", "ii" stays; long digit runs (site ids) are dropped.
fn season_token(t: &str) -> Option<String> {
    let t = t.trim();
    if t.is_empty() || is_filler(t) {
        return None;
    }
    let digits: String = t.chars().take_while(|c| c.is_ascii_digit()).collect();
    let rest = &t[digits.len()..];
    if !digits.is_empty() && matches!(rest, "" | "st" | "nd" | "rd" | "th") {
        return if digits.len() > 2 && digits.len() != 4 { None } else { Some(digits) };
    }
    Some(t.to_string())
}

/// 0-100: do these two titles name the SAME season? Unlike `title_similarity` there is no
/// "one contains the other" boost, so "Show" never matches "Show: Second Arc" (that is how a
/// season 2 request ended up playing season 1). Extra words on either side lower the score.
pub fn season_match(a: &str, b: &str) -> i32 {
    let norm = |s: &str| -> Vec<String> {
        let mut v: Vec<String> = s
            .to_lowercase()
            .split(|c: char| !c.is_alphanumeric())
            .filter_map(season_token)
            .collect();
        v.sort();
        v.dedup();
        v
    };
    let ta = norm(a);
    let tb = norm(b);
    if ta.is_empty() || tb.is_empty() {
        return 0;
    }
    let inter = ta.iter().filter(|t| tb.contains(t)).count();
    let union = ta.len() + tb.iter().filter(|t| !ta.contains(t)).count();
    let score = (inter * 100 / union) as i32;
    // A season number on one side only ("Show 2" vs "Show") means a different season.
    let nums = |v: &Vec<String>| -> Vec<String> {
        v.iter().filter(|t| t.len() <= 2 && t.chars().all(|c| c.is_ascii_digit())).cloned().collect()
    };
    if nums(&ta) != nums(&tb) {
        score / 2
    } else {
        score
    }
}

fn to_jstring(env: &mut JNIEnv, value: &str) -> jstring {
    match env.new_string(value) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_mrboomdev_awery_nativecore_NativeCore_rankStreamsNative<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    spec: JString<'local>,
) -> jstring {
    let spec: String = match env.get_string(&spec) {
        Ok(s) => s.into(),
        Err(_) => return std::ptr::null_mut(),
    };
    to_jstring(&mut env, &rank_streams(&spec))
}

#[no_mangle]
pub extern "system" fn Java_com_mrboomdev_awery_nativecore_NativeCore_seasonMatchNative<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    a: JString<'local>,
    b: JString<'local>,
) -> jint {
    let a: String = match env.get_string(&a) {
        Ok(s) => s.into(),
        Err(_) => return -1,
    };
    let b: String = match env.get_string(&b) {
        Ok(s) => s.into(),
        Err(_) => return -1,
    };
    season_match(&a, &b)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn season_match_tells_seasons_apart() {
        assert!(season_match("Jujutsu Kaisen Season 2", "jujutsu-kaisen-2nd-season-18413") >= 90);
        assert!(season_match("Jujutsu Kaisen", "jujutsu-kaisen-2nd-season-18413") < 50);
        assert!(season_match("Jujutsu Kaisen", "jujutsu-kaisen-18413") >= 90);
        assert_eq!(season_match("", "x"), 0);
    }

    #[test]
    fn quality_tier_beats_speed() {
        // 1080p that is slow still beats a quick 720p
        assert_eq!(rank_streams("0,1080,3500,1;0,720,100,1"), "0,1");
        // but sub always comes before dub
        assert_eq!(rank_streams("1,1080,100,1;0,480,100,1"), "1,0");
        // within a tier the faster one wins, equal ones keep their order
        assert_eq!(rank_streams("0,1080,2000,1;0,1080,200,1"), "1,0");
        assert_eq!(rank_streams("0,720,100,0;0,720,100,0"), "0,1");
        assert_eq!(rank_streams(""), "");
    }
}
