#include "subtitle.h"
#include <cstdio>

namespace anikazu {

static bool digit(char c) { return c >= '0' && c <= '9'; }

// Reads "[h]h:mm:ss.mmm" or "mm:ss.mmm" at s[i]. On success returns the end index and sets ms, else -1.
static long parse_time(const std::string &s, size_t i, long long &ms) {
    size_t n = s.size();
    long long a = 0; size_t d = 0;
    while(i + d < n && digit(s[i + d]) && d < 3) { a = a * 10 + (s[i + d] - '0'); d++; }
    if(d == 0 || d > 2 || i + d >= n || s[i + d] != ':') return -1;
    size_t p = i + d + 1;
    if(p + 1 >= n || !digit(s[p]) || !digit(s[p + 1])) return -1;
    long long b = (s[p] - '0') * 10 + (s[p + 1] - '0');
    p += 2;
    if(p >= n) return -1;
    long long h = 0, m = 0, sec = 0;
    if(s[p] == ':') {
        if(p + 2 >= n || !digit(s[p + 1]) || !digit(s[p + 2])) return -1;
        sec = (s[p + 1] - '0') * 10 + (s[p + 2] - '0');
        p += 3; h = a; m = b;
    } else { h = 0; m = a; sec = b; }
    if(p + 3 >= n || (s[p] != '.' && s[p] != ',') || !digit(s[p + 1]) || !digit(s[p + 2]) || !digit(s[p + 3])) return -1;
    long long frac = (s[p + 1] - '0') * 100 + (s[p + 2] - '0') * 10 + (s[p + 3] - '0');
    ms = ((h * 60 + m) * 60 + sec) * 1000 + frac;
    return (long)(p + 4);
}

static void shift_line(const std::string &line, long long offsetMs, bool srt, std::string &out) {
    size_t i = 0, n = line.size();
    char buf[40];
    while(i < n) {
        long long ms;
        long end = digit(line[i]) && (i == 0 || !digit(line[i - 1])) ? parse_time(line, i, ms) : -1;
        if(end < 0) { out.push_back(line[i++]); continue; }
        ms += offsetMs; if(ms < 0) ms = 0;
        std::snprintf(buf, sizeof buf, srt ? "%02lld:%02lld:%02lld,%03lld" : "%02lld:%02lld:%02lld.%03lld",
                      ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000);
        out += buf;
        i = (size_t)end;
    }
}

std::string shift_subtitle(const std::string &text, long long offsetMs, bool srt) {
    std::string out;
    out.reserve(text.size() + 16);
    size_t start = 0, n = text.size();
    while(start <= n) {
        size_t nl = text.find('\n', start);
        size_t stop = nl == std::string::npos ? n : nl;
        size_t lineEnd = stop > start && text[stop - 1] == '\r' ? stop - 1 : stop;
        if(nl == std::string::npos && lineEnd == start) break; // nothing after the last newline
        std::string line = text.substr(start, lineEnd - start);
        if(line.find("-->") != std::string::npos) shift_line(line, offsetMs, srt, out);
        else out += line;
        out.push_back('\n');
        if(nl == std::string::npos) break;
        start = nl + 1;
    }
    return out;
}

}
