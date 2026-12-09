package com.fjut.jw;

import com.fjut.jw.shared.attachment.AttachmentStore;
import com.fjut.jw.shared.common.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A-13 附件存储公共组件单测。
 * 覆盖:正常存储(UUID/年月分层)、大小超限拦截、类型拦截、空文件拦截、
 * resolve 路径越权(穿越/绝对路径/非法格式)拒绝、合法相对路径解析。
 */
class AttachmentStoreTest {

    @TempDir
    Path tempDir;

    private final Pattern RELATIVE_PATH = Pattern.compile("^\\d{6}/[0-9a-f-]{36}\\.pdf$");

    @Test
    void storesPdfWithUuidNameUnderMonthDir() throws Exception {
        byte[] content = "pdf-bytes".getBytes();
        MockMultipartFile file =
                new MockMultipartFile("file", "成绩单.pdf", "application/pdf", content);
        String relative = new AttachmentStore(tempDir.toString()).store(file);
        assertTrue(RELATIVE_PATH.matcher(relative).matches(),
                "相对路径应为 yyyyMM/uuid.pdf,实际:" + relative);
        Path onDisk = new AttachmentStore(tempDir.toString()).resolve(relative);
        assertTrue(onDisk.startsWith(tempDir.toAbsolutePath().normalize()));
        assertArrayEquals(content, Files.readAllBytes(onDisk));
    }

    @Test
    void rejectsOversizedFile() {
        MockMultipartFile file = new MockMultipartFile("file", "big.pdf", "application/pdf",
                new byte[(int) (AttachmentStore.MAX_SIZE_BYTES + 1)]);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> new AttachmentStore(tempDir.toString()).store(file));
        assertEquals(7006, ex.getErrorCode().getCode());
    }

    @Test
    void rejectsDisallowedExtension() {
        MockMultipartFile file = new MockMultipartFile("file", "virus.exe",
                "application/octet-stream", new byte[] {1});
        assertEquals(7006, assertThrows(BusinessException.class,
                () -> new AttachmentStore(tempDir.toString()).store(file))
                .getErrorCode().getCode());
    }

    @Test
    void rejectsMissingExtension() {
        MockMultipartFile file = new MockMultipartFile("file", "noext", "application/pdf",
                new byte[] {1});
        assertEquals(7006, assertThrows(BusinessException.class,
                () -> new AttachmentStore(tempDir.toString()).store(file))
                .getErrorCode().getCode());
    }

    @Test
    void rejectsEmptyFile() {
        MockMultipartFile file =
                new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[0]);
        assertEquals(7006, assertThrows(BusinessException.class,
                () -> new AttachmentStore(tempDir.toString()).store(file))
                .getErrorCode().getCode());
    }

    @Test
    void resolveRejectsTraversalAndIllegalPaths() {
        AttachmentStore attachmentStore = new AttachmentStore(tempDir.toString());
        assertThrows(BusinessException.class, () -> attachmentStore.resolve("../secret.yml"));
        assertThrows(BusinessException.class,
                () -> attachmentStore.resolve("202601/../../application.yml"));
        assertThrows(BusinessException.class,
                () -> attachmentStore.resolve("C:/windows/system32/x.pdf"));
        assertThrows(BusinessException.class, () -> attachmentStore.resolve("random.txt"));
        assertThrows(BusinessException.class, () -> attachmentStore.resolve(null));
    }

    @Test
    void resolveMapsLegalRelativePathInsideBaseDir() {
        Path resolved = new AttachmentStore(tempDir.toString())
                .resolve("202601/3f2b8c4e-1a2b-3c4d-5e6f-7a8b9c0d1e2f.pdf");
        assertEquals(tempDir.toAbsolutePath().normalize()
                .resolve("202601").resolve("3f2b8c4e-1a2b-3c4d-5e6f-7a8b9c0d1e2f.pdf"), resolved);
    }
}
