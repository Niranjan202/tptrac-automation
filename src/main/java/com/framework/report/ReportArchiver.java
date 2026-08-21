package com.framework.report;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Zips a directory tree. Used to package the Allure HTML report for email.
 *
 * Allure produces a directory of hundreds of files that is only usable intact — attaching
 * index.html alone gives the recipient a blank page, because the data it renders lives in
 * sibling files.
 */
public final class ReportArchiver {

    /** Everything is nested under this folder inside the zip. */
    private static final String ROOT_FOLDER = "allure-report";

    private ReportArchiver() {
    }

    /**
     * @param sourceDir directory to archive
     * @param zipFile   destination; overwritten if it exists
     * @return the zip path, or null when the source directory is missing or empty
     */
    public static Path zipDirectory(Path sourceDir, Path zipFile) throws IOException {
        if (!Files.isDirectory(sourceDir)) {
            return null;
        }
        try (var entries = Files.list(sourceDir)) {
            if (entries.findAny().isEmpty()) {
                return null;
            }
        }

        Files.createDirectories(zipFile.getParent());
        Files.deleteIfExists(zipFile);

        try (OutputStream out = Files.newOutputStream(zipFile);
             ZipOutputStream zip = new ZipOutputStream(out)) {

            Files.walkFileTree(sourceDir, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    // Entries are nested under a single top-level folder so extracting cannot
                    // scatter 40 files across the user's Downloads, and always use '/' —
                    // a zip built on Windows must still unpack correctly elsewhere.
                    String entryName = ROOT_FOLDER + "/"
                            + sourceDir.relativize(file).toString().replace('\\', '/');
                    zip.putNextEntry(new ZipEntry(entryName));
                    Files.copy(file, zip);
                    zip.closeEntry();
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        return zipFile;
    }
}
