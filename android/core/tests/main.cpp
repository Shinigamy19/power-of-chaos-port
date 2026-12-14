#include <cstdio>

#include "test_support.hpp"

int main() {
    for (const TestCase &test : test_registry()) {
        std::printf("[ RUN ] %s\n", test.name);
        test.fn();
    }
    int failures = failure_count();
    if (failures == 0) {
        std::printf("OK (%zu tests)\n", test_registry().size());
        return 0;
    }
    std::printf("%d check(s) failed\n", failures);
    return 1;
}
