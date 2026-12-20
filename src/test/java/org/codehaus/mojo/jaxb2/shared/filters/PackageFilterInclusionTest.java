package org.codehaus.mojo.jaxb2.shared.filters;

import java.io.File;
import java.io.FileFilter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

import org.codehaus.mojo.jaxb2.BufferingLog;
import org.codehaus.mojo.jaxb2.shared.FileSystemUtilities;
import org.codehaus.mojo.jaxb2.shared.filters.pattern.FileFilterAdapter;
import org.codehaus.mojo.jaxb2.shared.filters.pattern.PatternFileFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static java.io.File.separator;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author <a href="mailto:lj@jguru.se">Lennart J&ouml;relid</a>, jGuru Europe AB
 */
class PackageFilterInclusionTest {

    // Shared state
    private File baseDirectory;
    private File srcMainJavaDir;
    private BufferingLog log;
    private String contextRoot;

    @BeforeEach
    void setupSharedState() {

        log = new BufferingLog(BufferingLog.LogLevel.DEBUG);

        String basedir = System.getProperty("basedir");
        if (basedir == null) {
            baseDirectory = new File(getClass()
                            .getClassLoader()
                            .getResource("logback-test.xml")
                            .getPath())
                    .getParentFile()
                    .getParentFile()
                    .getParentFile();
        } else {
            baseDirectory = new File(basedir);
        }
        assertTrue(baseDirectory.exists() && baseDirectory.isDirectory());

        // Find all source files under the src/main/java directory.
        srcMainJavaDir = new File(basedir, "src/main/java");
        assertTrue(srcMainJavaDir.exists() && srcMainJavaDir.isDirectory());

        contextRoot = FileSystemUtilities.relativize(srcMainJavaDir.getPath(), baseDirectory, true);
    }

    @Test
    void validateExcludingPackageInfoFiles() {

        // Assemble
        final String rootPackagePath =
                contextRoot + separator + "org" + separator + "codehaus" + separator + "mojo" + separator + "jaxb2";
        final String excludeFilenamePattern = "package-info\\.java";
        final List<Filter<File>> excludedFilesIdentifierFilter =
                PatternFileFilter.createIncludeFilterList(log, excludeFilenamePattern);

        // Act
        final List<Path> sourceFiles = FileSystemUtilities.resolveRecursively(
                List.of(srcMainJavaDir.toPath()), excludedFilesIdentifierFilter, log);
        final SortedMap<String, Path> path2FileMap = mapFiles(sourceFiles);

        // Assert
        for (String current : path2FileMap.keySet()) {

            final String relativePath = current.startsWith(baseDirectory.getPath())
                    ? current.substring(baseDirectory.getPath().length() + 1)
                    : current;

            assertTrue(
                    relativePath.startsWith(rootPackagePath),
                    "Path " + relativePath + " did not start with the root package path " + rootPackagePath);
            assertFalse(current.contains("package-info"), "Path " + current + " was a package-info.java file.");
        }
    }

    @Test
    void validateIncludingSubTrees() {

        // Assemble
        final String locationPackageDirName = separator + "location" + separator;
        final FileFilterAdapter includeFilter = new FileFilterAdapter(new FileFilter() {
            @Override
            public boolean accept(final File pathname) {
                return pathname.getPath().contains(locationPackageDirName);
            }
        });
        includeFilter.initialize(log);

        final List<Path> allSourceFiles =
                FileSystemUtilities.resolveRecursively(List.of(srcMainJavaDir.toPath()), new ArrayList<>(), log);

        // Act
        final List<Path> result = FileSystemUtilities.filterFiles(allSourceFiles, includeFilter, log);
        final SortedMap<String, Path> path2FileMap = mapFiles(result);

        // Assert
        assertTrue(result.size() > 1);
        for (String current : path2FileMap.keySet()) {
            assertTrue(
                    current.contains(locationPackageDirName),
                    "Path " + current + " contained disallowed pattern " + locationPackageDirName);
        }
    }

    //
    // Private helpers
    //

    private SortedMap<String, Path> mapFiles(final List<Path> files) {

        final SortedMap<String, Path> toReturn = new TreeMap<>();
        for (Path current : files) {
            toReturn.put(current.toString(), current);
        }

        return toReturn;
    }
}
