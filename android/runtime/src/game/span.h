// A read-only stream over one part of a file. Several streams share the descriptor, so each keeps its own position.
#pragma once

#include <unistd.h>

#include <algorithm>
#include <cerrno>
#include <cstdint>
#include <cstdio>

namespace zb::game {

struct Span {
    int fd;
    int64_t start, len, pos;

    int read(char* buf, int n) {
        int64_t want = std::min<int64_t>(n, len - pos);
        if (want <= 0) return 0;
        ssize_t r;
        do r = pread64(fd, buf, static_cast<size_t>(want), start + pos);
        while (r < 0 && errno == EINTR);
        if (r > 0) pos += r;
        return static_cast<int>(r);
    }

    int64_t seek(int64_t off, int whence) {
        int64_t to = off + (whence == SEEK_CUR ? pos : whence == SEEK_END ? len : 0);
        if (to < 0) {
            errno = EINVAL;
            return -1;
        }
        return pos = to;
    }
};

}  // namespace zb::game
