#!/usr/bin/env python3
"""Fails when a compiled test JUnit would never run: JUnit Jupiter passes over
a `@Test` method that returns a value, and says nothing. In Kotlin that is a
test written `fun x() = runBlocking { ... }` whose last line is a value, such
as `assertNotNull(...)`, `assertFailsWith { ... }` or `assertIs<T>(...)`.

    python3 -I native/tool/test_returns.py <dir of test classes>...

Reads the class files themselves, so it needs no classpath: CI runs it on the
classes Gradle compiled for the tests, `build/classes/kotlin/**/test`, after
they ran. jvmcheck.sh and uilogic.sh do the same with TestReturns.kt. Prints
each such test and exits 1 when there is one; exits 2 when a directory holds
no test class at all, so a moved build directory is not a silent pass.
"""
import pathlib
import struct
import sys

# JUnit Jupiter's, and JUnit 4's, which kotlin("test") gives a Kotlin
# Multiplatform JVM target such as :ui's desktop one; JUnit 4 refuses a test
# that returns a value out loud, but its tests still count as tests here.
TESTS = ("Lorg/junit/jupiter/api/Test;", "Lorg/junit/Test;")
# The size of each constant pool entry after its tag, and the slots it takes.
FIXED = {3: (4, 1), 4: (4, 1), 5: (8, 2), 6: (8, 2), 7: (2, 1), 8: (2, 1), 9: (4, 1), 10: (4, 1),
         11: (4, 1), 12: (4, 1), 15: (3, 1), 16: (2, 1), 17: (4, 1), 18: (4, 1), 19: (2, 1), 20: (2, 1)}


class Reader:
    """A cursor over a class file's bytes."""

    def __init__(self, data):
        self.data, self.at = data, 0

    def take(self, n):
        self.at += n
        return self.data[self.at - n:self.at]

    def u1(self):
        return self.take(1)[0]

    def u2(self):
        return struct.unpack(">H", self.take(2))[0]

    def u4(self):
        return struct.unpack(">I", self.take(4))[0]


def constants(r):
    """The class file's UTF-8 constants by index; other entries are skipped."""
    utf8, i, count = {}, 1, r.u2()
    while i < count:
        tag = r.u1()
        if tag == 1:
            utf8[i] = r.take(r.u2()).decode("utf-8", "replace")
            i += 1
        else:
            size, slots = FIXED[tag]
            r.take(size)
            i += slots
    return utf8


def skip_value(r):
    tag = chr(r.u1())
    if tag == "e":
        r.take(4)
    elif tag == "@":
        skip_annotation(r)
    elif tag == "[":
        for _ in range(r.u2()):
            skip_value(r)
    else:
        r.take(2)


def skip_annotation(r):
    r.u2()
    for _ in range(r.u2()):
        r.u2()
        skip_value(r)


def annotations(r, utf8):
    """The type descriptors of a RuntimeVisibleAnnotations attribute."""
    types = []
    for _ in range(r.u2()):
        types.append(utf8.get(r.u2()))
        for _ in range(r.u2()):
            r.u2()
            skip_value(r)
    return types


def members(r, utf8):
    """Each field or method as (name, descriptor, annotation types)."""
    found = []
    for _ in range(r.u2()):
        r.u2()
        name, descriptor = utf8.get(r.u2()), utf8.get(r.u2())
        types = []
        for _ in range(r.u2()):
            attribute, length = utf8.get(r.u2()), r.u4()
            body = Reader(r.take(length))
            if attribute == "RuntimeVisibleAnnotations":
                types += annotations(body, utf8)
        found.append((name, descriptor, types))
    return found


def returning_tests(path):
    """The class's `@Test` methods whose descriptor returns something, and whether it has tests."""
    r = Reader(path.read_bytes())
    if r.u4() != 0xCAFEBABE:
        return [], False
    r.take(4)
    utf8 = constants(r)
    r.take(6)
    r.take(2 * r.u2())
    members(r, utf8)
    tests = [(name, descriptor) for name, descriptor, types in members(r, utf8) if any(t in types for t in TESTS)]
    return [f"{name}{descriptor}" for name, descriptor in tests if not descriptor.endswith(")V")], bool(tests)


def main(dirs):
    status = 0
    for d in map(pathlib.Path, dirs):
        any_tests = False
        for path in sorted(d.rglob("*.class")):
            returning, has_tests = returning_tests(path)
            any_tests |= has_tests
            for method in returning:
                print(f"NOT RUN BY JUNIT: {path.relative_to(d).with_suffix('')}.{method}")
                status = 1
        if not any_tests:
            print(f"no @Test classes in {d}")
            status = status or 2
    if status == 1:
        print("A test that returns a value never runs: end it with an assertion that returns nothing, "
              "or write it `= runBlocking<Unit> { ... }`")
    return status


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]) if sys.argv[1:] else "usage: test_returns.py <dir of test classes>...")
