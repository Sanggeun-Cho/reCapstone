package com.back.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.back.support.FileTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** drive_item 스키마 제약 (V4__drive.sql). */
class DriveSchemaTest extends FileTestSupport {

    @Test
    @DisplayName("TRASH-16: 다른 스페이스의 폴더를 original_parent_id로 넣으면 DB가 거부한다")
    void originalParentMustBeInSameSpace() throws Exception {
        assign(alice, s2, bob);
        long otherSpaceFolder = as(bob, () -> fileService.createFolder(bob, s2,
                new com.back.file.api.FileDto.FolderReq(null, "other")));
        long f = uploadOne(null, "f.txt", "x");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE drive_item SET original_parent_id = ? WHERE id = ?", otherSpaceFolder, f))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("TRASH-17: 원래 폴더를 영구 삭제하면 original_parent_id만 null이 되고, 복구하면 최상위로 돌아간다")
    void purgedOriginalFolderRestoresToTop() throws Exception {
        long d = folder(null, "D");
        long f = uploadOne(d, "f.txt", "x");
        trash(f);
        trash(d);
        assertThat(item(f).getOriginalParentId()).isEqualTo(d);

        as(bob, () -> {
            trashService.purge(bob, s, d);
            return null;
        });

        assertThat(item(f).getOriginalParentId()).isNull();
        assertThat(item(f).getSpaceId()).isEqualTo(s);
        as(bob, () -> trashService.restore(bob, s, f));
        assertThat(item(f).getParentId()).isNull();
    }
}
