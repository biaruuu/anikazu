#pragma once
#include <string>

namespace anikazu {
/** Moves every "00:01:02,345 --> ..." time in an SRT or VTT text by offsetMs (never below zero). */
std::string shift_subtitle(const std::string &text, long long offsetMs, bool srt);
}
