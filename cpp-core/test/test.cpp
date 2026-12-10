#include "../subtitle.h"
#include <cassert>
#include <cstdio>
using namespace anikazu;
int main() {
    assert(shift_subtitle("1\r\n00:00:01,000 --> 00:00:02,500\r\nHi 10:20:30,400\r\n", 1500, true)
           == "1\n00:00:02,500 --> 00:00:04,000\nHi 10:20:30,400\n");
    assert(shift_subtitle("WEBVTT\n\n01:02.003 --> 01:03.000 line:90%\nx\n", -2000, false)
           == "WEBVTT\n\n00:01:00.003 --> 00:01:01.000 line:90%\nx\n");
    assert(shift_subtitle("00:00:00,500 --> 00:00:01,000", -5000, true) == "00:00:00,000 --> 00:00:00,000\n");
    assert(shift_subtitle("", 100, true).empty());
    std::puts("ok");
}
