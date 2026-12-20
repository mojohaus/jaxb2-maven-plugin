package org.codehaus.mojo.jaxb2.shared;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.codehaus.mojo.jaxb2.AbstractJaxbMojo;
import org.codehaus.mojo.jaxb2.BufferingLog;
import org.codehaus.mojo.jaxb2.PropertyResources;
import org.codehaus.mojo.jaxb2.javageneration.XjcMojo;
import org.codehaus.mojo.jaxb2.shared.filters.Filter;
import org.codehaus.mojo.jaxb2.shared.filters.Filters;
import org.codehaus.mojo.jaxb2.shared.filters.pattern.PatternFileFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author <a href="mailto:lj@jguru.se">Lennart J&ouml;relid</a>, jGuru Europe AB
 * @since 2.0
 */
class FileSystemUtilitiesTest {

    // Shared state
    private File fsUtilitiesDirectory;
    private File canonicalsDirectory;
    private File testFile1;
    private File testFile2;
    private File srcTestResources;
    private BufferingLog log;

    @BeforeEach
    void setupSharedState() {

        this.log = new BufferingLog(BufferingLog.LogLevel.DEBUG);

        final URL fsUtilitiesDirUrl = getClass().getClassLoader().getResource("testdata/shared/filesystemutilities");
        fsUtilitiesDirectory = new File(fsUtilitiesDirUrl.getPath());
        canonicalsDirectory = new File(fsUtilitiesDirectory, "canonicals");

        assertTrue(FileSystemUtilities.EXISTING_DIRECTORY.accept(fsUtilitiesDirectory));
        assertTrue(FileSystemUtilities.EXISTING_DIRECTORY.accept(canonicalsDirectory));

        testFile2 = new File(fsUtilitiesDirectory, "TestFile2.txt");
        testFile1 = new File(canonicalsDirectory, "TestFile1.txt");

        assertTrue(FileSystemUtilities.EXISTING_FILE.accept(testFile1));
        assertTrue(FileSystemUtilities.EXISTING_FILE.accept(testFile2));

        final URL testdataDir = getClass().getClassLoader().getResource("testdata");
        srcTestResources = new File(testdataDir.getPath()).getParentFile();
        assertTrue(FileSystemUtilities.EXISTING_DIRECTORY.accept(srcTestResources));
    }

    @Test
    void validateGettingUrlForFile() {

        // Assemble
        final String relativePath = "testdata/shared/filesystemutilities/canonicals/TestFile1.txt";
        final URL expected = getClass().getClassLoader().getResource(relativePath);

        // Act
        final URL result = FileSystemUtilities.getUrlFor(testFile1);

        // Assert
        assertEquals(expected, result);
    }

    @Test
    void validateCanonicalFileAndPath() {

        // Assemble
        final File unitUnderTest = new File(canonicalsDirectory, "../TestFile2.txt");

        // Act
        final String cPath1 = FileSystemUtilities.getCanonicalPath(unitUnderTest);
        final String cPath2 = FileSystemUtilities.getCanonicalPath(testFile2);

        final File cFile1 = FileSystemUtilities.getCanonicalFile(unitUnderTest);
        final File cFile2 = FileSystemUtilities.getCanonicalFile(testFile2);

        // Assert
        assertEquals(cPath1, cPath2);
        assertEquals(cFile1, cFile2);
    }

    @Test
    void validateExceptionOnGettingExistingFileWithRelativePathAndNullBasedir() {
        final String relativePath = "testdata/shared/filesystemutilities/TestFile2.txt";
        final File incorrectNullBaseDir = null;
        assertThrows(
                NullPointerException.class,
                () ->

                        // Act & Assert
                        FileSystemUtilities.getExistingFile(relativePath, incorrectNullBaseDir));
    }

    @Test
    void validateSimplifiedFileExistenceRetrieval() {

        // Assemble
        final String absolutePath = FileSystemUtilities.getCanonicalPath(testFile2);
        final String aNonExistentAbsolutePath = new File(canonicalsDirectory, "nonExistent.txt").getAbsolutePath();
        final String relativePath = "canonicals/TestFile1.txt";
        final String aNonExistentRelativePath = "canonicals/doesNotExist.pdf";

        // Act
        final File absoluteFile = FileSystemUtilities.getExistingFile(absolutePath, null);
        final File nonExistentAbsoluteFile = FileSystemUtilities.getExistingFile(aNonExistentAbsolutePath, null);

        final File relativeFile = FileSystemUtilities.getExistingFile(relativePath, fsUtilitiesDirectory);
        final File nonExistentRelativeFile =
                FileSystemUtilities.getExistingFile(aNonExistentRelativePath, fsUtilitiesDirectory);

        // Assert
        assertNotNull(absoluteFile);
        assertNull(nonExistentAbsoluteFile);
        assertNotNull(relativeFile);
        assertNull(nonExistentRelativeFile);
    }

    @Test
    void validateExceptionOnNullFileListWhenResolvingFilesAndRemovingExclusions() {
        final List<File> incorrectNullFileList = null;
        assertThrows(
                NullPointerException.class,
                () ->

                        // Act & Assert
                        FileSystemUtilities.resolveRecursively(incorrectNullFileList, null, log));
    }

    @Test
    void validateFilteredDirectoryListingUsingIncludeFilters() {

        // Assemble
        final URL aDirURL = getClass().getClassLoader().getResource("testdata/shared/filefilter/exclusion");
        final File dir = new File(aDirURL.getPath());

        final List<Filter<File>> textFiles = PatternFileFilter.createIncludeFilterList(log, "\\.txt");
        final List<Filter<File>> xmlFiles = PatternFileFilter.createIncludeFilterList(log, "\\.xml");
        final List<Filter<File>> allFiles = PatternFileFilter.createIncludeFilterList(log, "\\.*");

        // Act & Assert
        assertEquals(2, FileSystemUtilities.listFiles(dir, allFiles, log).size());

        final List<File> textFilesList = FileSystemUtilities.listFiles(dir, textFiles, log);
        assertEquals(1, textFilesList.size());
        assertEquals("TextFile.txt", textFilesList.get(0).getName());

        final List<File> xmlFilesList = FileSystemUtilities.listFiles(dir, xmlFiles, log);
        assertEquals(1, xmlFilesList.size());
        assertEquals("AnXmlFile.xml", xmlFilesList.get(0).getName());
    }

    @Test
    @SuppressWarnings("all")
    void validateFilteredDirectoryListingUsingExcludeFilters() {

        // Assemble
        final URL aDirURL = getClass().getClassLoader().getResource("testdata/shared/filefilter/exclusion");
        final File exclusionDir = new File(aDirURL.getPath());

        final List<Filter<File>> noTextFiles = PatternFileFilter.createExcludeFilterList(log, "\\.txt");
        final List<Filter<File>> noXmlFiles = PatternFileFilter.createExcludeFilterList(log, "\\.xml");
        final List<Filter<File>> noFiles = PatternFileFilter.createExcludeFilterList(log, "\\.*");

        // Act & Assert
        assertEquals(
                0, FileSystemUtilities.listFiles(exclusionDir, noFiles, log).size());

        final List<File> noXmlFilesList = FileSystemUtilities.listFiles(exclusionDir, noXmlFiles, log);
        assertEquals(1, noXmlFilesList.size());
        assertEquals("TextFile.txt", noXmlFilesList.get(0).getName());

        final List<File> noTextFilesList = FileSystemUtilities.listFiles(exclusionDir, noTextFiles, log);
        assertEquals(1, noTextFilesList.size());
        assertEquals("AnXmlFile.xml", noTextFilesList.get(0).getName());
    }

    @Test
    void validateResolveRecursively() {

        // Assemble
        final URL fileFilterDirUrl = getClass().getClassLoader().getResource("testdata/shared/filefilter");
        final File fileFilterDir = new File(fileFilterDirUrl.getPath());

        final List<File> fileList = new ArrayList<>();
        fileList.add(fsUtilitiesDirectory);
        fileList.add(fileFilterDir);

        final List<Filter<File>> noTextFilesPattern = PatternFileFilter.createIncludeFilterList(log, "\\.txt");

        // Act
        final List<File> result = FileSystemUtilities.resolveRecursively(fileList, noTextFilesPattern, log);

        // Assert
        assertEquals(1, result.size());
        assertEquals("AnXmlFile.xml", result.get(0).getName());
    }

    @Test
    void validateDefaultExclusionsIncludeDotDirectories() {

        // Assemble
        final URL fileFilterDirUrl = getClass().getClassLoader().getResource("testdata/shared/standard/exclusions");
        final File fileFilterDir = new File(fileFilterDirUrl.getPath());

        final List<File> fileList = new ArrayList<>();
        fileList.add(fileFilterDir);

        final List<Filter<File>> standardExcludeFilters = AbstractJaxbMojo.STANDARD_EXCLUDE_FILTERS;
        Filters.initialize(log, standardExcludeFilters);

        // Act
        final List<File> result = FileSystemUtilities.resolveRecursively(fileList, standardExcludeFilters, log);

        // Assert
        final StringBuilder builder = new StringBuilder();
        for (File current : result) {
            builder.append(current.getPath() + ", ");
        }
        assertEquals(1, result.size());
        assertEquals("someFile.log", result.get(0).getName());
    }

    @Test
    void validateStandardSourceExclusionsApplyWithinDirectories(@TempDir File xsdDir) throws IOException {

        // Assemble
        final File schema = touch(xsdDir, "schema.xsd");
        touch(xsdDir, "README.md");
        touch(xsdDir, "notes.txt");
        touch(xsdDir, "catalog.xml");
        touch(xsdDir, "bindings.xjb");
        touch(new File(xsdDir, "nested"), "more-notes.txt");

        final List<Filter<File>> excludeFilters = XjcMojo.STANDARD_SOURCE_EXCLUDE_FILTERS;
        Filters.initialize(log, excludeFilters);

        // Act
        final List<File> result = FileSystemUtilities.resolveRecursively(Arrays.asList(xsdDir), excludeFilters, log);

        // Assert: a file is excluded when any of the filters matches it
        assertEquals(Arrays.asList(schema), result);
    }

    @Test
    void validateStandardXjbExclusionsKeepXmlBindings(@TempDir File xjbDir) throws IOException {

        // Assemble
        final File xjb = touch(xjbDir, "bindings.xjb");
        final File xml = touch(xjbDir, "bindings.xml");
        touch(xjbDir, "README.txt");
        touch(xjbDir, "schema.xsd");

        final List<Filter<File>> excludeFilters = XjcMojo.STANDARD_XJB_EXCLUDE_FILTERS;
        Filters.initialize(log, excludeFilters);

        // Act
        final List<File> result = FileSystemUtilities.resolveRecursively(Arrays.asList(xjbDir), excludeFilters, log);

        // Assert
        assertEquals(2, result.size(), String.valueOf(result));
        assertTrue(result.contains(xjb));
        assertTrue(result.contains(xml));
    }

    private static File touch(final File directory, final String name) throws IOException {
        Files.createDirectories(directory.toPath());
        return Files.createFile(new File(directory, name).toPath()).toFile();
    }

    @Test
    void validateResolvingFilesAndRemovingExclusions() {

        // Assemble
        final URL fileFilterDirUrl = getClass().getClassLoader().getResource("testdata/shared/filefilter");
        final File fileFilterDir = new File(fileFilterDirUrl.getPath());
        final File depsPropertiesFile = new File(fileFilterDir.getParentFile(), "deps1.properties");

        final List<File> fileList = new ArrayList<>();
        fileList.add(fsUtilitiesDirectory);
        fileList.add(fileFilterDir);
        fileList.add(depsPropertiesFile);

        final List<Filter<File>> matchTextFiles = PatternFileFilter.createIncludeFilterList(log, "\\.txt");
        final List<Filter<File>> matchXmlFiles = PatternFileFilter.createIncludeFilterList(log, "\\.xml");
        final List<Filter<File>> matchNonexistentFiles =
                PatternFileFilter.createIncludeFilterList(log, "\\.nonexistent");

        // Act
        final List<File> noTextFiles = FileSystemUtilities.resolveRecursively(fileList, matchTextFiles, log);
        final List<File> noXmlFiles = FileSystemUtilities.resolveRecursively(fileList, matchXmlFiles, log);
        final List<File> allFiles = FileSystemUtilities.resolveRecursively(fileList, matchNonexistentFiles, log);
        final List<File> noFilterFiles = FileSystemUtilities.resolveRecursively(fileList, null, log);

        // Assert
        assertEquals(2, noTextFiles.size());
        assertEquals(4, noXmlFiles.size());
        assertEquals(5, allFiles.size());
        assertEquals(5, noFilterFiles.size());

        final List<String> canonicalPathsForExplicitlyAddedFiles =
                getRelativeCanonicalPaths(noFilterFiles, depsPropertiesFile.getParentFile());
        assertTrue(canonicalPathsForExplicitlyAddedFiles.contains("/deps1.properties"));

        final List<String> canonicalPathsForNoTextFiles =
                getRelativeCanonicalPaths(noTextFiles, depsPropertiesFile.getParentFile());
        assertTrue(canonicalPathsForNoTextFiles.contains("/deps1.properties"));
        assertTrue(canonicalPathsForNoTextFiles.contains("/filefilter/exclusion/AnXmlFile.xml"));

        final List<String> canonicalPathsForNoXmlFiles =
                getRelativeCanonicalPaths(noXmlFiles, depsPropertiesFile.getParentFile());
        assertTrue(canonicalPathsForNoXmlFiles.contains("/deps1.properties"));
        assertTrue(canonicalPathsForNoXmlFiles.contains("/filefilter/exclusion/TextFile.txt"));
        assertTrue(canonicalPathsForNoXmlFiles.contains("/filesystemutilities/TestFile2.txt"));
        assertTrue(canonicalPathsForNoXmlFiles.contains("/filesystemutilities/canonicals/TestFile1.txt"));

        final List<String> canonicalPathsForAllFiles =
                getRelativeCanonicalPaths(allFiles, depsPropertiesFile.getParentFile());
        assertTrue(canonicalPathsForAllFiles.contains("/deps1.properties"));
        assertTrue(canonicalPathsForAllFiles.contains("/filefilter/exclusion/TextFile.txt"));
        assertTrue(canonicalPathsForAllFiles.contains("/filesystemutilities/TestFile2.txt"));
        assertTrue(canonicalPathsForAllFiles.contains("/filesystemutilities/canonicals/TestFile1.txt"));
        assertTrue(canonicalPathsForAllFiles.contains("/filefilter/exclusion/AnXmlFile.xml"));
    }

    @Test
    void validateBufferingLog() {

        // Assemble
        final BufferingLog log = new BufferingLog(BufferingLog.LogLevel.INFO);

        // Act
        log.debug("debug");
        log.info("info", new NullPointerException("Blah!"));
        log.warn("warn");
        log.error(new IllegalArgumentException("Gnat"));

        // Assert
        final SortedMap<String, Throwable> logBuffer = log.getLogBuffer();
        final List<String> keys = new ArrayList<>(logBuffer.keySet());

        assertEquals(3, keys.size());

        assertEquals("000: (INFO) info", keys.get(0));
        assertEquals("001: (WARN) warn", keys.get(1));
        assertEquals("002: (ERROR) ", keys.get(2));

        assertEquals("Blah!", logBuffer.get(keys.get(0)).getMessage());
        assertNull(logBuffer.get(keys.get(1)));
        assertInstanceOf(IllegalArgumentException.class, logBuffer.get(keys.get(2)));
    }

    @Test
    void validateFilteringFiles() {

        // Assemble
        final BufferingLog log = new BufferingLog(BufferingLog.LogLevel.DEBUG);
        final URL sharedDirUrl = getClass().getClassLoader().getResource("testdata/shared");
        final File basedir = new File(sharedDirUrl.getPath());
        final List<Filter<File>> excludeTextFiles = PatternFileFilter.createIncludeFilterList(log, "txt");

        // Act
        final List<File> result = FileSystemUtilities.filterFiles(
                basedir, null, "filefilter/exclusion", log, "testFiles", excludeTextFiles);

        // Assert
        assertEquals(1, result.size());

        final File theFile = result.get(0);
        assertEquals("AnXmlFile.xml", theFile.getName());
    }

    @Test
    void validateFilterFilesKeepsExplicitlyNamedFilesMatchedByExcludePatterns() {

        // Assemble
        final BufferingLog log = new BufferingLog(BufferingLog.LogLevel.DEBUG);
        final List<String> sources =
                Arrays.asList("filefilter/exclusion/AnXmlFile.xml", "filefilter/exclusion/TextFile.txt");
        final URL sharedDirUrl = getClass().getClassLoader().getResource("testdata/shared");
        final File basedir = new File(sharedDirUrl.getPath());
        final List<Filter<File>> excludeTextFiles = PatternFileFilter.createIncludeFilterList(log, "\\.txt");

        // Act
        final List<File> result = FileSystemUtilities.filterFiles(
                basedir, sources, "filefilter/exclusion", log, "testFiles", excludeTextFiles);

        // Assert: both files were named explicitly, so the pattern matching TextFile.txt does not drop it.
        assertEquals(
                Arrays.asList("AnXmlFile.xml", "TextFile.txt"),
                result.stream().map(File::getName).collect(Collectors.toList()));
    }

    @Test
    void validateFilterFilesAppliesExcludeFiltersOnlyWithinSourceDirectories(@TempDir final File basedir)
            throws IOException {

        // Assemble
        final BufferingLog log = new BufferingLog(BufferingLog.LogLevel.DEBUG);
        final File schemaDir = new File(basedir, "src/main/xsd");
        assertTrue(schemaDir.mkdirs());
        for (String name : Arrays.asList("address.xsd", "orders.xml", "notes.txt", "README.md")) {
            assertTrue(new File(schemaDir, name).createNewFile());
        }
        final List<String> sources = Arrays.asList("src/main/xsd", "src/main/xsd/orders.xml");

        // Act
        final List<File> result = FileSystemUtilities.filterFiles(
                basedir, sources, "src/main/xsd", log, "sources", AbstractJaxbMojo.STANDARD_EXCLUDE_FILTERS);

        // Assert: the standard filters still drop orders.xml, notes.txt and README.md found in the directory,
        // while orders.xml is used because it is listed by name.
        assertEquals(
                Arrays.asList("address.xsd", "orders.xml"),
                result.stream().map(File::getName).sorted().collect(Collectors.toList()));
    }

    @Test
    void validateGettingFileForJar() {

        // Assemble
        final String jarPath = "testdata/shared/nazgul-tools-validation-aspect-4.0.1.jar";
        final URL resource = getClass().getClassLoader().getResource(jarPath);
        assertNotNull(resource);

        // Act
        final File jarFile = FileSystemUtilities.getFileFor(resource, "UTF-8");
        final String relativized = FileSystemUtilities.relativize(jarFile.getPath(), srcTestResources, true);

        // Assert
        assertTrue(jarFile.exists());
        assertTrue(jarFile.isFile());
        assertEquals(jarPath.replace("/", File.separator), relativized);
    }

    @Test
    void validateGettingFileForClassURL() {

        // Assemble
        final URL streamingDhURL =
                Test.class.getProtectionDomain().getCodeSource().getLocation();
        assertNotNull(streamingDhURL);

        // Act
        final File jarFile = FileSystemUtilities.getFileFor(streamingDhURL, "UTF-8");

        // Assert
        assertTrue(jarFile.exists());
        assertTrue(jarFile.isFile());
    }

    @Test
    void validateGettingFileForClassResourceURL() {

        // Assemble
        final String classResource = PropertyResources.class.getName().replace(".", "/") + ".class";
        final URL resource = getClass().getClassLoader().getResource(classResource);
        assertNotNull(resource);

        // Act
        final File jarFile = FileSystemUtilities.getFileFor(resource, "UTF-8");

        // Assert
        assertTrue(jarFile.exists());
        assertTrue(jarFile.isFile());
    }

    @Test
    void validateUrlEncodingAndDecoding() throws Exception {

        // Assemble
        final String resourcePath = "testdata/shared/urlhandling/file with spaces.txt";
        final URL dirUrl = getClass().getClassLoader().getResource(resourcePath);
        assertNotNull(dirUrl);

        // Act
        final String normalizedPath = dirUrl.toURI().normalize().toURL().getPath();
        final String decoded = URLDecoder.decode(normalizedPath, StandardCharsets.UTF_8);

        // Assert
        assertTrue(normalizedPath.endsWith("file%20with%20spaces.txt"));
        assertTrue(decoded.endsWith("file with spaces.txt"));
    }

    @Test
    void validateGettingFileForUrlWithSpaces() {

        // Assemble
        final String resourcePath = "testdata/shared/urlhandling/file with spaces.txt";
        final URL resource = getClass().getClassLoader().getResource(resourcePath);
        assertNotNull(resource);

        // Act
        final File file = FileSystemUtilities.getFileFor(resource, "UTF-8");

        // Assert
        assertNotNull(file);
        assertTrue(file.exists());
        assertTrue(file.isFile());
        assertEquals("file with spaces.txt", file.getName());
    }

    @Test
    void validateGettingFileForUrlWithPlusCharacter() throws Exception {

        // Assemble
        final File tempFile = File.createTempFile("file+with+plus", ".txt");
        tempFile.deleteOnExit();
        final URL fileUrl = tempFile.toURI().toURL();

        // Act
        final File resolvedFile = FileSystemUtilities.getFileFor(fileUrl, "UTF-8");

        // Assert
        assertNotNull(resolvedFile);
        assertTrue(resolvedFile.exists());
        assertEquals(tempFile.getCanonicalPath(), resolvedFile.getCanonicalPath());
    }

    @Test
    void validateRelativizingPaths() throws Exception {

        // Assemble
        final String path = "/project/backend/foobar/my-schema.xsd";
        final SortedMap<String, String> parentDir2Expected = new TreeMap<>();
        parentDir2Expected.put("/", "project/backend/foobar/my-schema.xsd");
        parentDir2Expected.put("/project", "backend/foobar/my-schema.xsd");
        parentDir2Expected.put("/project/", "backend/foobar/my-schema.xsd");
        // When path is NOT under parentDir, the absolute path must be preserved (GitHub #313)
        parentDir2Expected.put("", "/project/backend/foobar/my-schema.xsd");
        parentDir2Expected.put("/not/a/path", "/project/backend/foobar/my-schema.xsd");

        // Act & Assert
        for (Map.Entry<String, String> current : parentDir2Expected.entrySet()) {

            final String expectedMessage = "Given parent dir [" + current.getKey() + "], expected ["
                    + current.getValue() + "] from [" + path + "] but found: ";

            final String result = FileSystemUtilities.relativize(path, new File(current.getKey()), true);

            assertEquals(current.getValue(), result, expectedMessage + result);
        }
    }

    @Test
    void validateContainsNonAscii() {
        assertFalse(FileSystemUtilities.containsNonAscii(null));
        assertFalse(FileSystemUtilities.containsNonAscii(""));
        assertFalse(FileSystemUtilities.containsNonAscii("ascii-only-string"));
        assertFalse(FileSystemUtilities.containsNonAscii("/Users/test/projects/src/main/xsd/schema.xsd"));
        assertFalse(FileSystemUtilities.containsNonAscii(
                "path with spaces and special chars: !#$%&'()*+,-./:;<=>?@[]^_`{|}~"));

        assertTrue(FileSystemUtilities.containsNonAscii("æøå"));
        assertTrue(FileSystemUtilities.containsNonAscii(
                "/Users/blabla/æøå/src/main/resources/mets/submissionDescription.xsd"));
        assertTrue(FileSystemUtilities.containsNonAscii("C:\\Users\\café\\schema.xsd"));
        assertTrue(FileSystemUtilities.containsNonAscii("日本語/schema.xsd"));
    }

    @Test
    void validateContainsFiles(@TempDir final File tempDir) throws Exception {

        // Null and non-existent
        assertFalse(FileSystemUtilities.containsFiles(null));
        assertFalse(FileSystemUtilities.containsFiles(new File(tempDir, "does-not-exist")));

        // Empty directory
        final File emptyDir = new File(tempDir, "empty");
        assertTrue(emptyDir.mkdir());
        assertFalse(FileSystemUtilities.containsFiles(emptyDir));

        // Directory with only empty subdirectory
        final File subDir = new File(emptyDir, "subdir");
        assertTrue(subDir.mkdir());
        assertFalse(FileSystemUtilities.containsFiles(emptyDir));

        // Regular file itself is not a directory with files
        final File aFile = new File(subDir, "test.txt");
        assertTrue(aFile.createNewFile());
        assertFalse(FileSystemUtilities.containsFiles(aFile));

        // Directory containing nested file
        assertTrue(FileSystemUtilities.containsFiles(emptyDir));
        assertTrue(FileSystemUtilities.containsFiles(subDir));
    }

    //
    // Private helpers
    //

    private List<String> getRelativeCanonicalPaths(final List<File> fileList, final File cutoff) {

        final String cutoffPath = FileSystemUtilities.getCanonicalPath(cutoff).replace(File.separator, "/");
        final List<String> toReturn = new ArrayList<>();

        for (File current : fileList) {

            final String canPath = FileSystemUtilities.getCanonicalPath(current).replace(File.separator, "/");
            if (!canPath.startsWith(cutoffPath)) {
                throw new IllegalArgumentException("Illegal cutoff provided. Cutoff: [" + cutoffPath
                        + "] must be a parent to CanonicalPath [" + canPath + "]");
            }

            toReturn.add(canPath.substring(cutoffPath.length()));
        }
        toReturn.sort(null);

        return toReturn;
    }
}
