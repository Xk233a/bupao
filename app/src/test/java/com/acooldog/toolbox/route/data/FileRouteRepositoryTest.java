package com.acooldog.toolbox.route.data;

import com.acooldog.toolbox.route.domain.model.RouteDefinition;
import com.acooldog.toolbox.route.domain.model.RoutePoint;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class FileRouteRepositoryTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private FileRouteRepository repository;
    private File directory;
    private final List<RoutePoint> points = Arrays.asList(
            new RoutePoint(116.4, 39.9, 116.39, 39.89, 50),
            new RoutePoint(116.41, 39.91, 116.40, 39.90, 51));

    @Before public void setUp() throws IOException {
        directory = temporary.newFolder("routes");
        repository = new FileRouteRepository(directory);
    }

    @Test public void scanKeepsGoodRoutesAndReportsBadOnes() throws Exception {
        repository.saveRoute("good", points);
        assertTrue(new File(directory, "broken.json").mkdir());
        assertTrue(new File(directory, "bad.json").createNewFile());
        List<String> skipped = new java.util.ArrayList<>();
        assertEquals(1, repository.scanRoutes(skipped).size());
        assertEquals(2, skipped.size());
        assertEquals(3, directory.list().length);
    }

    @Test public void interruptedImportRestoresFilesAndSettingsOnNextRead() throws Exception {
        String id = repository.saveRoute("old", points).getId();
        String text = repository.readRouteText(id);
        repository.beginImport(Arrays.asList(id, "new.json"), "before");
        repository.writeRouteText(id, text.replace("old", "new"));
        repository.writeRouteText("new.json", text);
        FileRouteRepository reopened = new FileRouteRepository(directory);
        reopened.setRecovery(value -> assertEquals("before", value));
        assertEquals(1, reopened.getRoutes().size());
        assertEquals(text, reopened.readRouteText(id));
        assertNull(reopened.getRoute("new.json"));
    }

    @Test public void duplicateNamesPreserveBothRoutes() throws Exception {
        RouteDefinition first = repository.saveRoute("晨跑", points);
        byte[] original = Files.readAllBytes(first.getFile().toPath());
        RouteDefinition second = repository.saveRoute("晨跑", points);
        assertNotEquals(first.getId(), second.getId());
        assertArrayEquals(original, Files.readAllBytes(first.getFile().toPath()));
        assertEquals(2, repository.getRoutes().size());
    }

    @Test public void sanitizedNameCollisionsDoNotOverwrite() throws Exception {
        RouteDefinition first = repository.saveRoute("a/b", points);
        RouteDefinition second = repository.saveRoute("a:b", points);
        assertNotEquals(first.getId(), second.getId());
        assertEquals("a/b", repository.getRoute(first.getId()).getName());
    }

    @Test public void renamePreservesIdCreationTimeAndOtherRoutes() throws Exception {
        RouteDefinition first = repository.saveRoute("one", points);
        RouteDefinition other = repository.saveRoute("two", points);
        byte[] otherBytes = Files.readAllBytes(other.getFile().toPath());
        RouteDefinition renamed = repository.updateRoute(first.getId(), "two", points, null);
        assertEquals(first.getId(), renamed.getId());
        assertEquals(first.getCreatedAt(), renamed.getCreatedAt());
        assertEquals("two", repository.getRoute(first.getId()).getName());
        assertArrayEquals(otherBytes, Files.readAllBytes(other.getFile().toPath()));
        assertEquals(2, repository.getRoutes().size());
    }

    @Test public void repeatedImportPreservesBothCopies() throws Exception {
        RouteDefinition source = repository.saveRoute("source", points);
        byte[] json = Files.readAllBytes(source.getFile().toPath());
        RouteDefinition first = repository.importRoute("shared.json", new ByteArrayInputStream(json));
        RouteDefinition second = repository.importRoute("shared.json", new ByteArrayInputStream(json));
        assertNotEquals(first.getId(), second.getId());
        assertEquals(3, repository.getRoutes().size());
    }

    @Test public void malformedImportDoesNotChangeExistingFile() throws Exception {
        RouteDefinition existing = repository.saveRoute("shared", points);
        byte[] original = Files.readAllBytes(existing.getFile().toPath());
        assertThrows(IOException.class, () -> repository.importRoute("shared", input("{bad json")));
        assertArrayEquals(original, Files.readAllBytes(existing.getFile().toPath()));
        assertEquals(1, directory.list().length);
    }

    @Test public void importRejectsEmptyOrInvalidCoordinates() {
        assertThrows(IOException.class, () -> repository.importRoute("empty", input("[]")));
        String invalid = "{\"bdLongitude\":116,\"bdLatitude\":91,\"wgsLongitude\":116,\"wgsLatitude\":39}";
        assertThrows(IOException.class, () -> repository.importRoute("invalid", input("[" + invalid + "," + invalid + "]")));
        String nonFinite = "{\"bdLongitude\":\"NaN\",\"bdLatitude\":39,\"wgsLongitude\":116,\"wgsLatitude\":39}";
        assertThrows(IOException.class, () -> repository.importRoute("nan", input("[" + nonFinite + "," + nonFinite + "]")));
        assertEquals(0, directory.list().length);
    }

    @Test public void oversizedImportStopsWithoutWriting() {
        byte[] bytes = new byte[FileRouteRepository.MAX_ROUTE_BYTES + 1];
        assertThrows(IOException.class, () -> repository.importRoute("huge", new ByteArrayInputStream(bytes)));
        assertEquals(0, directory.list().length);
    }

    @Test public void traversalCannotReadUpdateOrDeleteOtherFiles() throws Exception {
        File outside = temporary.newFile("outside.json");
        Files.write(outside.toPath(), "private".getBytes(StandardCharsets.UTF_8));
        assertThrows(IOException.class, () -> repository.getRoute("../outside.json"));
        assertThrows(IOException.class, () -> repository.deleteRoute("../outside.json"));
        assertThrows(IOException.class, () -> repository.updateRoute("../outside.json", "x", points, null));
        assertTrue(outside.exists());
    }

    @Test public void symlinkCannotEscapeRouteDirectory() throws Exception {
        File outside = temporary.newFile("outside.json");
        try {
            Files.createSymbolicLink(new File(directory, "link.json").toPath(), outside.toPath());
        } catch (IOException | UnsupportedOperationException unavailable) {
            org.junit.Assume.assumeNoException("symbolic links unavailable on this platform", unavailable);
        }
        assertThrows(IOException.class, () -> repository.getRoute("link.json"));
        assertThrows(IOException.class, () -> repository.deleteRoute("link.json"));
        assertTrue(outside.exists());
    }

    @Test public void failedReplacementPreservesOriginalAndCleansTemporaryFiles() throws Exception {
        RouteDefinition existing = repository.saveRoute("safe", points);
        byte[] original = Files.readAllBytes(existing.getFile().toPath());
        char[] characters = new char[FileRouteRepository.MAX_ROUTE_BYTES];
        Arrays.fill(characters, 'x');
        assertThrows(IOException.class, () -> repository.updateRoute(existing.getId(), new String(characters), points, null));
        assertArrayEquals(original, Files.readAllBytes(existing.getFile().toPath()));
        assertEquals(1, directory.list().length);
    }

    @Test public void missingUpdateDoesNotRecreateDeletedRoute() {
        assertThrows(IOException.class, () -> repository.updateRoute("missing.json", "x", points, null));
        assertEquals(0, directory.list().length);
    }

    @Test public void longUnicodeNamesRemainWritable() throws Exception {
        String name = String.join("", java.util.Collections.nCopies(200, "路线"));
        RouteDefinition route = repository.saveRoute(name, points);
        assertEquals(name, repository.getRoute(route.getId()).getName());
        assertTrue(route.getFile().getName().getBytes(StandardCharsets.UTF_8).length < 255);
    }

    @Test public void readAllRouteTextsReturnsRawFileContent() throws Exception {
        RouteDefinition saved = repository.saveRoute("raw", points);
        java.util.Map<String, String> texts = repository.readAllRouteTexts();
        assertEquals(1, texts.size());
        String content = texts.get(saved.getId());
        assertNotNull(content);
        assertArrayEquals(
                Files.readAllBytes(saved.getFile().toPath()),
                content.getBytes(StandardCharsets.UTF_8));
    }

    @Test public void writeRouteTextCreatesFileWithByteFidelity() throws Exception {
        String handwritten = "{\"name\":\"手写路线\",\"createdAt\":1,\"updatedAt\":2,\"points\":["
                + "{\"bdLongitude\":116.4,\"bdLatitude\":39.9,\"wgsLongitude\":116.39,\"wgsLatitude\":39.89,\"altitude\":50},"
                + "{\"bdLongitude\":116.41,\"bdLatitude\":39.91,\"wgsLongitude\":116.40,\"wgsLatitude\":39.90,\"altitude\":51}]}";
        repository.writeRouteText("handwritten.route.json", handwritten);
        java.util.Map<String, String> texts = repository.readAllRouteTexts();
        assertEquals(handwritten, texts.get("handwritten.route.json"));
        RouteDefinition decoded = repository.getRoute("handwritten.route.json");
        assertEquals("手写路线", decoded.getName());
    }

    @Test public void writeRouteTextOverwritesExistingRoute() throws Exception {
        RouteDefinition saved = repository.saveRoute("replaced", points);
        String replacement = "{\"name\":\"新内容\",\"createdAt\":5,\"updatedAt\":6,\"points\":["
                + "{\"bdLongitude\":116.4,\"bdLatitude\":39.9,\"wgsLongitude\":116.39,\"wgsLatitude\":39.89,\"altitude\":50},"
                + "{\"bdLongitude\":116.42,\"bdLatitude\":39.92,\"wgsLongitude\":116.41,\"wgsLatitude\":39.91,\"altitude\":52}]}";
        repository.writeRouteText(saved.getId(), replacement);
        assertEquals(replacement, repository.readAllRouteTexts().get(saved.getId()));
        assertEquals("新内容", repository.getRoute(saved.getId()).getName());
        assertEquals(1, directory.list().length);
    }

    @Test public void writeRouteTextRejectsInvalidContentWithoutWriting() {
        assertThrows(IOException.class, () -> repository.writeRouteText("bad.json", "{not json"));
        assertThrows(IOException.class, () -> repository.writeRouteText("short.json", "{\"points\":[]}"));
        assertEquals(0, directory.list().length);
    }

    @Test public void listRouteIdsReadsNamesWithoutLoadingBodies() throws Exception {
        File route = new File(directory, "oversized.json");
        try (java.io.RandomAccessFile file = new java.io.RandomAccessFile(route, "rw")) {
            file.setLength(FileRouteRepository.MAX_ROUTE_BYTES + 1L);
        }
        assertTrue(new File(directory, "directory.json").mkdir());
        assertTrue(new File(directory, "part.tmp").createNewFile());
        assertEquals(java.util.Collections.singletonList("oversized.json"), repository.listRouteIds());
        assertThrows(IOException.class, repository::readAllRouteTexts);
    }

    @Test public void validateRouteTextRejectsInvalidContentWithoutWriting() throws Exception {
        RouteDefinition saved = repository.saveRoute("existing", points);
        String content = repository.readAllRouteTexts().get(saved.getId());
        repository.validateRouteText("valid.json", content);
        assertThrows(IOException.class, () -> repository.validateRouteText("..", content));
        assertThrows(IOException.class, () -> repository.validateRouteText(".json", content));
        assertThrows(IOException.class, () -> repository.validateRouteText("invalid.json", "{}"));
        assertThrows(IOException.class, () -> repository.validateRouteText("short.json", "[]"));
        char[] multibyte = new char[FileRouteRepository.MAX_ROUTE_BYTES / 3 + 1];
        Arrays.fill(multibyte, '路');
        IOException oversized = assertThrows(IOException.class,
                () -> repository.validateRouteText("huge.json", new String(multibyte)));
        assertTrue(oversized.getMessage().contains("8 MiB"));
        assertEquals(java.util.Collections.singletonMap(saved.getId(), content), repository.readAllRouteTexts());
    }

    @Test public void writeRouteTextRejectsOversizedContent() {
        char[] characters = new char[FileRouteRepository.MAX_ROUTE_BYTES];
        java.util.Arrays.fill(characters, 'x');
        assertThrows(IOException.class, () -> repository.writeRouteText("huge.json", new String(characters)));
        assertEquals(0, directory.list().length);
    }

    @Test public void writeRouteTextRejectsInvalidIds() throws Exception {
        File outside = temporary.newFile("outside.json");
        Files.write(outside.toPath(), "private".getBytes(StandardCharsets.UTF_8));
        RouteDefinition saved = repository.saveRoute("kept", points);
        String content = new String(Files.readAllBytes(saved.getFile().toPath()), StandardCharsets.UTF_8);
        assertThrows(IOException.class, () -> repository.writeRouteText("../outside.json", content));
        assertThrows(IOException.class, () -> repository.writeRouteText("noextension", content));
        assertTrue(outside.exists());
        assertEquals("private", new String(Files.readAllBytes(outside.toPath()), StandardCharsets.UTF_8));
    }

    private ByteArrayInputStream input(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }
}
