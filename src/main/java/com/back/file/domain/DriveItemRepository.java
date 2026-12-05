package com.back.file.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface DriveItemRepository extends JpaRepository<DriveItem, Long> {

    Optional<DriveItem> findByIdAndSpaceId(long id, long spaceId);

    /**
     * 휴지통에 있지 않은 항목인지. 자기 자신과 조상이 모두 휴지통 표시가 없어야 한다.
     * 휴지통 항목은 트리에서 떼어 두므로, 조상을 따라 올라가 최상위에 닿았을 때 그 최상위에 표시가 없으면 된다.
     */
    @Query(value = """
            WITH RECURSIVE up AS (
                SELECT id, parent_id, trashed_at FROM drive_item WHERE id = :id AND space_id = :spaceId
                UNION ALL
                SELECT p.id, p.parent_id, p.trashed_at FROM drive_item p JOIN up ON p.id = up.parent_id
            )
            SELECT count(*) = 0 FROM up WHERE trashed_at IS NOT NULL
            """, nativeQuery = true)
    boolean isActive(long id, long spaceId);

    /** 폴더의 조상 id (자기 자신 포함). 이동 대상이 자기 하위인지 판단한다. */
    @Query(value = """
            WITH RECURSIVE up AS (
                SELECT id, parent_id FROM drive_item WHERE id = :id
                UNION ALL
                SELECT p.id, p.parent_id FROM drive_item p JOIN up ON p.id = up.parent_id
            )
            SELECT id FROM up
            """, nativeQuery = true)
    List<Long> ancestorIds(long id);

    /**
     * {@code itemIds} 중 자신이나 조상이 {@code containerIds}에 드는 항목의 id. 인수인계서에서 첨부한 폴더 아래에 있는 파일을 찾는다.
     * 두 목록 모두 비어 있으면 안 된다.
     */
    @Query(value = """
            WITH RECURSIVE up AS (
                SELECT id AS item_id, id, parent_id FROM drive_item WHERE id IN (:itemIds)
                UNION ALL
                SELECT up.item_id, p.id, p.parent_id FROM drive_item p JOIN up ON p.id = up.parent_id
            )
            SELECT DISTINCT item_id FROM up WHERE id IN (:containerIds)
            """, nativeQuery = true)
    List<Long> findContainedIn(Collection<Long> itemIds, Collection<Long> containerIds);

    /** 항목과 그 하위 전체의 id (휴지통에서 떼어 둔 항목은 포함되지 않는다). */
    @Query(value = """
            WITH RECURSIVE down AS (
                SELECT id FROM drive_item WHERE id = :id
                UNION ALL
                SELECT c.id FROM drive_item c JOIN down ON c.parent_id = down.id
            )
            SELECT id FROM down
            """, nativeQuery = true)
    List<Long> subtreeIds(long id);

    /** 항목 아래 가장 깊은 폴더가 항목보다 몇 단계 아래인지 (항목이 폴더면 0부터). 폴더가 없으면 -1. */
    @Query(value = """
            WITH RECURSIVE down AS (
                SELECT id, type, 0 AS level FROM drive_item WHERE id = :id
                UNION ALL
                SELECT c.id, c.type, down.level + 1 FROM drive_item c JOIN down ON c.parent_id = down.id
            )
            SELECT coalesce(max(level), -1) FROM down WHERE type = 'FOLDER'
            """, nativeQuery = true)
    int folderHeight(long id);

    /** 하위 항목의 깊이를 {@code delta}만큼 바꾼다 (이동·복구). 항목 자신은 엔티티로 바꾼다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            WITH RECURSIVE down AS (
                SELECT id FROM drive_item WHERE parent_id = :id
                UNION ALL
                SELECT c.id FROM drive_item c JOIN down ON c.parent_id = down.id
            )
            UPDATE drive_item SET depth = depth + :delta WHERE id IN (SELECT id FROM down)
            """, nativeQuery = true)
    int shiftDescendantDepth(long id, int delta);

    /** 폴더 안(휴지통 제외)의 이름 키. {@code parentId}가 null이면 최상위. */
    default List<String> nameKeysIn(long spaceId, Long parentId) {
        return parentId == null ? rootNameKeys(spaceId) : childNameKeys(spaceId, parentId);
    }

    /** 폴더 안(휴지통 제외)에서 이름 키가 같은 항목. {@code parentId}가 null이면 최상위. */
    default Optional<DriveItem> findByName(long spaceId, Long parentId, String nameKey) {
        return parentId == null ? findRootByName(spaceId, nameKey) : findChildByName(spaceId, parentId, nameKey);
    }

    @Query("select i.nameKey from DriveItem i where i.spaceId = :spaceId and i.parentId is null and i.trashedAt is null")
    List<String> rootNameKeys(long spaceId);

    @Query("select i.nameKey from DriveItem i where i.spaceId = :spaceId and i.parentId = :parentId")
    List<String> childNameKeys(long spaceId, long parentId);

    @Query("""
            select i from DriveItem i
            where i.spaceId = :spaceId and i.parentId is null and i.trashedAt is null and i.nameKey = :nameKey
            """)
    Optional<DriveItem> findRootByName(long spaceId, String nameKey);

    @Query("""
            select i from DriveItem i
            where i.spaceId = :spaceId and i.parentId = :parentId and i.nameKey = :nameKey
            """)
    Optional<DriveItem> findChildByName(long spaceId, long parentId, String nameKey);

    List<DriveItem> findBySpaceIdAndTrashedAtIsNotNull(long spaceId);

    boolean existsBySpaceIdAndTrashedAtIsNotNull(long spaceId);

    /** 보관 기간이 지난 휴지통 항목이 있는 스페이스 (정책 8.5 제5항). */
    @Query("select distinct i.spaceId from DriveItem i where i.trashedAt <= :cutoff")
    List<Long> findSpaceIdsWithTrashBefore(Instant cutoff);

    /** 스페이스에서 보관 기간이 지난 휴지통 항목. 스페이스 행을 잠근 뒤에 읽는다. */
    @Query("select i.id from DriveItem i where i.spaceId = :spaceId and i.trashedAt <= :cutoff")
    List<Long> findTrashedBefore(long spaceId, Instant cutoff);

    /** 항목과 그 하위 전체 중 파일 (영구 삭제할 저장소 키와 이벤트용). */
    @Query(value = """
            WITH RECURSIVE down AS (
                SELECT id FROM drive_item WHERE id = :id
                UNION ALL
                SELECT c.id FROM drive_item c JOIN down ON c.parent_id = down.id
            )
            SELECT i.* FROM drive_item i WHERE i.id IN (SELECT id FROM down) AND i.type = 'FILE'
            """, nativeQuery = true)
    List<DriveItem> findFilesInSubtree(long id);

    /**
     * 항목과 그 하위 전체를 한 문장으로 지운다. 자기 참조 FK는 문장이 끝날 때 검사하므로 한 번에 지울 수 있다.
     * id 목록을 넘기지 않으므로 하위 항목이 많아도 바인딩 변수 수 제한에 걸리지 않는다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            WITH RECURSIVE down AS (
                SELECT id FROM drive_item WHERE id = :id
                UNION ALL
                SELECT c.id FROM drive_item c JOIN down ON c.parent_id = down.id
            )
            DELETE FROM drive_item WHERE id IN (SELECT id FROM down)
            """, nativeQuery = true)
    int deleteSubtree(long id);

    @Query(value = "SELECT count(*) > 0 FROM drive_item WHERE storage_key = :storageKey", nativeQuery = true)
    boolean existsByStorageKey(String storageKey);

    /**
     * 스페이스 안 항목들의 정보와 최상위부터의 경로. 다른 스페이스의 id나 없는 id는 결과에 없다.
     * 휴지통 항목은 트리에서 떼어 두므로, 조상을 따라 올라가는 길에 휴지통 표시가 하나라도 있으면 휴지통에 있는 것이다.
     * 인수인계서의 첨부·제외 검사와 스냅샷이 쓴다.
     */
    @Query(value = """
            WITH RECURSIVE up AS (
                SELECT i.id AS item_id, i.id, i.name, i.parent_id, i.trashed_at, 1 AS level
                FROM drive_item i
                WHERE i.space_id = :spaceId AND i.id IN (:ids) AND i.deleted_at IS NULL
                UNION ALL
                SELECT up.item_id, p.id, p.name, p.parent_id, p.trashed_at, up.level + 1
                FROM drive_item p JOIN up ON p.id = up.parent_id
            )
            SELECT i.id AS "id", i.type AS "type", i.name AS "name", i.size AS "size", i.content_type AS "contentType",
                   '/' || string_agg(up.name, '/' ORDER BY up.level DESC) AS "path",
                   bool_or(up.trashed_at IS NOT NULL) AS "trashed"
            FROM up JOIN drive_item i ON i.id = up.item_id
            GROUP BY i.id, i.type, i.name, i.size, i.content_type
            """, nativeQuery = true)
    List<ItemInfo> findInfos(long spaceId, Collection<Long> ids);

    /** 폴더 아래(하위 폴더 포함)의 파일과 경로. {@code folderPath}는 폴더의 경로다. 휴지통 항목은 떼어 두므로 나오지 않는다. 경로순 */
    @Query(value = """
            WITH RECURSIVE down AS (
                SELECT id, type, CAST(:folderPath AS TEXT) AS path FROM drive_item WHERE id = :folderId
                UNION ALL
                SELECT c.id, c.type, down.path || '/' || c.name
                FROM drive_item c JOIN down ON c.parent_id = down.id
                WHERE c.deleted_at IS NULL
            )
            SELECT i.id AS "id", i.type AS "type", i.name AS "name", i.size AS "size", i.content_type AS "contentType",
                   down.path AS "path", FALSE AS "trashed"
            FROM down JOIN drive_item i ON i.id = down.id
            WHERE down.type = 'FILE'
            ORDER BY down.path COLLATE "C", i.id
            """, nativeQuery = true)
    List<ItemInfo> findFilesUnder(long folderId, String folderPath);

    /** 항목 정보와 경로 ({@link #findInfos}) */
    interface ItemInfo {

        Long getId();

        String getType();

        String getName();

        Long getSize();

        String getContentType();

        String getPath();

        Boolean getTrashed();

        default boolean isFolder() {
            return DriveItem.Type.FOLDER.name().equals(getType());
        }
    }
}
