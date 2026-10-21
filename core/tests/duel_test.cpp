#include <cstdio>

#include "poc/duel.hpp"

static int failures = 0;

#define EXPECT_EQ(actual, expected)                                            \
    do {                                                                       \
        auto a_ = (actual);                                                    \
        auto e_ = (expected);                                                  \
        if (a_ != e_) {                                                        \
            std::printf("FAIL %s:%d: %s == %s (got %d, want %d)\n", __FILE__,  \
                        __LINE__, #actual, #expected, (int)a_, (int)e_);       \
            ++failures;                                                        \
        }                                                                      \
    } while (0)

int main() {
    EXPECT_EQ(poc::duel::starting_life_points(), 8000);
    if (failures == 0) {
        std::printf("OK\n");
        return 0;
    }
    return 1;
}
