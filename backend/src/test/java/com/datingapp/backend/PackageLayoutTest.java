package com.datingapp.backend;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Root issue A8 (fixed 2026-12-22): package names are lower case, and every source file sits in the directory its
 * package names, letter case included. Windows and macOS compile a mismatch without complaint; a Linux checkout
 * does not find the classes where the package says they are. Checked for the main and the test sources.
 */
class PackageLayoutTest {

    private static final Pattern PACKAGE = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);
    private static final Pattern LOWER_CASE_PACKAGE = Pattern.compile("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)*");

    @Test
    void everyPackageIsLowerCaseAndMatchesItsDirectoryExactly() throws IOException {
        List<String> problems = new ArrayList<>();
        int checked = 0;
        for (String root : List.of("src/main/java", "src/test/java")){
            Path base = Path.of(root);
            assertThat(base).as("run from the backend folder").isDirectory();
            try (Stream<Path> files = Files.walk(base)){
                for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()){
                    checked++;
                    Matcher matcher = PACKAGE.matcher(Files.readString(file, StandardCharsets.UTF_8));
                    String declared = matcher.find() ? matcher.group(1) : "";
                    Path parent = base.relativize(file).getParent();
                    String directory = parent == null ? "" : parent.toString().replace(file.getFileSystem().getSeparator(), ".");
                    if (!declared.equals(directory)){
                        problems.add(file + ": package '" + declared + "' but directory '" + directory + "'");
                    }
                    if (!declared.isEmpty() && !LOWER_CASE_PACKAGE.matcher(declared).matches()){
                        problems.add(file + ": package '" + declared + "' is not lower case");
                    }
                }
            }
        }

        assertThat(checked).as("sources were found").isGreaterThan(100);
        assertThat(problems).isEmpty();
    }
}
