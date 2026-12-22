// Host check of the OBB reader: two streams over one descriptor, limits and every seek mode.
#include "../android/runtime/src/game/span.h"

#include <cassert>
#include <cstring>

int main() {
    FILE* f = tmpfile();
    fputs("xxxxHELLOWORLDyyyy", f);
    fflush(f);
    zb::game::Span a{fileno(f), 4, 10, 0}, b = a;
    char buf[32] = {};
    assert(a.read(buf, 5) == 5 && !memcmp(buf, "HELLO", 5));
    assert(b.read(buf, 32) == 10 && !memcmp(buf, "HELLOWORLD", 10));  // stops at its own end, not at the file's
    assert(b.read(buf, 1) == 0);
    assert(a.read(buf, 5) == 5 && !memcmp(buf, "WORLD", 5));  // b did not move a
    assert(a.seek(0, SEEK_END) == 10 && a.seek(-3, SEEK_CUR) == 7 && a.read(buf, 9) == 3 && !memcmp(buf, "RLD", 3));
    assert(a.seek(2, SEEK_SET) == 2 && a.read(buf, 1) == 1 && buf[0] == 'L');
    assert(a.seek(-1, SEEK_SET) == -1 && a.seek(50, SEEK_SET) == 50 && a.read(buf, 1) == 0);
    puts("span ok");
}
