package com.back.handover.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.handover.domain.ModuleCatalog.FieldSpec;
import com.back.handover.domain.ModuleCatalog.ModuleSpec;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 모듈 카탈로그 (정책 별표 1). */
class ModuleCatalogTest {

    @Test
    @DisplayName("MOD-02: 항목 72개, 필수 39개, 모듈별 항목 수 5·10·8·11·7·6·7·6·9·3, 제목 항목은 모듈마다 1개")
    void counts() {
        List<ModuleSpec> modules = ModuleCatalog.all();
        List<FieldSpec> fields = modules.stream().flatMap(module -> module.fields().stream()).toList();

        assertThat(fields).hasSize(72);
        assertThat(fields).filteredOn(FieldSpec::required).hasSize(39);
        assertThat(modules).extracting(module -> module.fields().size())
                .containsExactly(5, 10, 8, 11, 7, 6, 7, 6, 9, 3);
        assertThat(modules).allSatisfy(module ->
                assertThat(module.fields()).as(module.type().name()).filteredOn(FieldSpec::title).hasSize(1));
    }

    @Test
    @DisplayName("MOD-06: 모든 항목의 라벨, 안내 문구, 예시가 비어 있지 않다 (선택지·예/아니오 항목은 예시만)")
    void textsAreFilled() {
        for (ModuleSpec module : ModuleCatalog.all()) {
            assertThat(module.label()).as(module.type() + " 이름").isNotBlank();
            assertThat(module.description()).as(module.type() + " 설명").isNotBlank();
            for (FieldSpec field : module.fields()) {
                String name = module.type() + "." + field.key();
                assertThat(field.label()).as(name + " 라벨").isNotBlank();
                assertThat(field.example()).as(name + " 예시").isNotBlank();
                if (field.type() != FieldType.SELECT && field.type() != FieldType.BOOLEAN) {
                    assertThat(field.hint()).as(name + " 안내 문구").isNotBlank();
                }
            }
        }
    }
}
