#pragma once

#include <cstdio>
#include <string>
#include <vector>

// Minimal self-registering test framework (no external dependencies, so the
// host toolchain stays a plain C++17 compiler + CTest).

struct TestCase {
    const char *name;
    void (*fn)();
};

inline std::vector<TestCase> &test_registry() {
    static std::vector<TestCase> registry;
    return registry;
}

inline int &failure_count() {
    static int failures = 0;
    return failures;
}

#define TEST(name)                                                        \
    static void name();                                                   \
    static const bool registered_##name =                                 \
        (test_registry().push_back({#name, &name}), true);                \
    static void name()

#define CHECK(cond)                                                       \
    do {                                                                  \
        if (!(cond)) {                                                    \
            std::printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond);   \
            ++failure_count();                                            \
        }                                                                 \
    } while (0)

#define CHECK_EQ(actual, expected)                                        \
    do {                                                                  \
        auto a_ = (actual);                                               \
        auto e_ = (expected);                                             \
        if (!(a_ == e_)) {                                                \
            std::printf("FAIL %s:%d: %s == %s\n", __FILE__, __LINE__,     \
                        #actual, #expected);                              \
            ++failure_count();                                            \
        }                                                                 \
    } while (0)
