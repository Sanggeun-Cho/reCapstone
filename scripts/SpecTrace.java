import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * TEST_SPEC 추적 (#24, spec-trace). TEST_SPEC.md의 케이스 ID와 테스트의 {@code @DisplayName} ID를 대조해 표로 보여 준다.
 *
 * <p>실행: {@code java scripts/SpecTrace.java [저장소 루트]}. 결과는 {@code $GITHUB_STEP_SUMMARY}가 있으면 그 파일에, 없으면 표준
 * 출력에 쓴다. 정보용이므로 항상 0으로 끝난다.
 *
 * <p>대조 규칙
 * <ol>
 *   <li>테스트의 {@code AUTH-06b}는 명세에 {@code AUTH-06b}가 있으면 그 ID로, 없으면 기본 ID {@code AUTH-06}을 덮은 것으로 센다.
 *   <li>명세에 없는 테스트 ID는 따로 보여 준다.
 *   <li>ROADMAP "대상 테스트" 칸의 {@code X-*}, 범위({@code X-01~03·08~20}), 나열({@code HO-05a·31a})을 해석한다. 괄호는 이름표로만
 *       보여 주고, 해석하지 못한 토큰은 "해석 못 함"으로 적는다.
 *   <li>{@code 🔁}, {@code (삭제)}, "Sn에서 검증"·{@code (Sn)}처럼 미뤄진 ID는 경고에서 뺀다.
 * </ol>
 */
public class SpecTrace {

    private static final Pattern SPEC_ROW = Pattern.compile("^\\|\\s*([A-Z]+-\\d+[a-z0-9]*)\\s*\\|(.*)$");
    private static final Pattern DISPLAY_NAME = Pattern.compile("@DisplayName\\(\\s*\"([^\"]*)\"");
    private static final Pattern ID_PREFIX = Pattern.compile("^[A-Z]+-\\d");
    /** 테스트 ID 묶음 안의 토큰. "FILE-06·07b"의 07b처럼 접두어가 없으면 앞 토큰의 접두어를 물려받는다 */
    private static final Pattern TEST_ID_TOKEN = Pattern.compile("([A-Z]+)-(\\d+[a-z0-9]*)|(?<=[·,]\\s?)(\\d+[a-z0-9]*)");
    private static final Pattern DEFER_REPEAT = Pattern.compile("🔁\\s*(D-\\d+)?");
    /** 다른 슬라이스에서 검증할 케이스. TEST_SPEC은 행 끝에 "(S5)"처럼 적는다 */
    private static final Pattern DEFER_LATER = Pattern.compile("S\\d+에서 검증|\\(S\\d+\\)");
    private static final Pattern BASE_NUMBER = Pattern.compile("^([A-Z]+)-(\\d+)");

    record SpecCase(String id, String status) {
        boolean deferred() {
            return !status.isEmpty();
        }
    }

    record Slice(String name, boolean done, String targets) {
    }

    public static void main(String[] args) throws IOException {
        // Windows 콘솔의 기본 인코딩과 상관없이 UTF-8로 쓴다
        System.setOut(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, StandardCharsets.UTF_8));
        Path root = Path.of(args.length > 0 ? args[0] : ".");
        Map<String, SpecCase> spec = readSpec(root.resolve("TEST_SPEC.md"));
        Map<String, Set<String>> testIds = readTestIds(root.resolve("src/test"));
        List<Slice> slices = readSlices(root.resolve("ROADMAP.md"));

        // 1) 명세 ID마다 덮는 테스트
        Map<String, Set<String>> covered = new TreeMap<>();
        Map<String, Set<String>> unknown = new TreeMap<>();
        testIds.forEach((id, files) -> {
            String target = spec.containsKey(id) ? id : baseId(id);
            if (target != null && spec.containsKey(target)) {
                covered.computeIfAbsent(target, k -> new TreeSet<>()).addAll(files);
            } else {
                unknown.computeIfAbsent(id, k -> new TreeSet<>()).addAll(files);
            }
        });

        // 2) 완료된 슬라이스의 대상 ID 중 테스트가 없는 것
        List<String[]> warnings = new ArrayList<>();
        List<String> unparsed = new ArrayList<>();
        for (Slice slice : slices) {
            if (!slice.done()) {
                continue;
            }
            Map<String, String> targets = expandTargets(slice.targets(), spec.keySet(), unparsed, slice.name());
            targets.forEach((id, label) -> {
                SpecCase c = spec.get(id);
                if (c != null && !c.deferred() && !covered.containsKey(id)) {
                    warnings.add(new String[] {id, slice.name(), label});
                }
            });
        }

        String report = render(spec, covered, unknown, warnings, unparsed, slices);
        String summary = System.getenv("GITHUB_STEP_SUMMARY");
        if (summary != null && !summary.isBlank()) {
            Files.writeString(Path.of(summary), report, StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            System.out.println("spec-trace: 잡 요약에 기록했습니다. 경고 " + warnings.size() + "건");
        } else {
            System.out.println(report);
        }
        if (!warnings.isEmpty() && System.getenv("GITHUB_ACTIONS") != null) {
            System.out.println("::warning title=spec-trace::완료된 슬라이스의 대상인데 테스트가 없는 ID " + warnings.size() + "건 (잡 요약 참고)");
        }
    }

    static Map<String, SpecCase> readSpec(Path file) throws IOException {
        Map<String, SpecCase> spec = new LinkedHashMap<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            Matcher m = SPEC_ROW.matcher(line);
            if (!m.find()) {
                continue;
            }
            String rest = m.group(2);
            List<String> marks = new ArrayList<>();
            Matcher repeat = DEFER_REPEAT.matcher(rest);
            if (repeat.find()) {
                marks.add(repeat.group(1) == null ? "🔁" : "🔁 " + repeat.group(1));
            }
            if (rest.contains("(삭제)")) {
                marks.add("(삭제)");
            }
            Matcher later = DEFER_LATER.matcher(rest);
            if (later.find()) {
                marks.add(later.group());
            }
            spec.putIfAbsent(m.group(1), new SpecCase(m.group(1), String.join(", ", marks)));
        }
        return spec;
    }

    static Map<String, Set<String>> readTestIds(Path testRoot) throws IOException {
        Map<String, Set<String>> ids = new TreeMap<>();
        try (Stream<Path> files = Files.walk(testRoot)) {
            files.filter(p -> p.toString().endsWith(".java")).forEach(p -> {
                String source;
                try {
                    source = Files.readString(p, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                Matcher dn = DISPLAY_NAME.matcher(source);
                while (dn.find()) {
                    for (String id : parseTestIds(dn.group(1))) {
                        ids.computeIfAbsent(id, k -> new TreeSet<>()).add(p.getFileName().toString());
                    }
                }
            });
        }
        return ids;
    }

    /** "FILE-06·07b: ..." → [FILE-06, FILE-07b]. 콜론 앞부분만 본다 */
    static List<String> parseTestIds(String displayName) {
        int colon = displayName.indexOf(':');
        if (colon < 0 || !ID_PREFIX.matcher(displayName).find()) {
            return List.of();
        }
        String head = displayName.substring(0, colon);
        List<String> ids = new ArrayList<>();
        String prefix = null;
        Matcher m = TEST_ID_TOKEN.matcher(head);
        while (m.find()) {
            if (m.group(1) != null) {
                prefix = m.group(1);
                ids.add(prefix + "-" + m.group(2));
            } else if (prefix != null) {
                ids.add(prefix + "-" + m.group(3));
            }
        }
        return ids;
    }

    static List<Slice> readSlices(Path roadmap) throws IOException {
        List<Slice> slices = new ArrayList<>();
        for (String line : Files.readAllLines(roadmap, StandardCharsets.UTF_8)) {
            if (!line.startsWith("| **S")) {
                continue;
            }
            String[] cells = line.split("\\|", -1);
            if (cells.length < 6) {
                continue;
            }
            String name = cells[1].replace("*", "").trim();
            boolean done = cells[4].contains("완료");
            slices.add(new Slice(name, done, cells[5].trim()));
        }
        return slices;
    }

    /** 대상 테스트 칸을 명세 ID → 이름표로 푼다. 해석하지 못한 토큰은 unparsed에 남긴다 */
    static Map<String, String> expandTargets(String cell, Set<String> specIds, List<String> unparsed, String slice) {
        Map<String, String> out = new TreeMap<>();
        for (String raw : cell.split(",")) {
            String token = raw.trim();
            if (token.isEmpty()) {
                continue;
            }
            Matcher head = Pattern.compile("^([A-Z]+)-(.+)$").matcher(token);
            if (!head.matches()) {
                unparsed.add(slice + ": " + token);
                continue;
            }
            String prefix = head.group(1);
            String body = head.group(2);
            if (body.equals("*")) {
                specIds.stream().filter(id -> id.startsWith(prefix + "-")).forEach(id -> out.put(id, ""));
                continue;
            }
            boolean ok = true;
            for (String part : body.split("·")) {
                Matcher pm = Pattern.compile("^(\\d+)([a-z0-9]*)(?:~(\\d+))?\\s*(?:\\(([^)]*)\\))?$").matcher(part.trim());
                if (!pm.matches()) {
                    ok = false;
                    break;
                }
                String label = pm.group(4) == null ? "" : pm.group(4);
                if (pm.group(3) != null) {
                    int from = Integer.parseInt(pm.group(1));
                    int to = Integer.parseInt(pm.group(3));
                    specIds.stream().filter(id -> inRange(id, prefix, from, to)).forEach(id -> out.put(id, label));
                } else if (!pm.group(2).isEmpty()) {
                    out.put(prefix + "-" + pm.group(1) + pm.group(2), label);
                } else {
                    int n = Integer.parseInt(pm.group(1));
                    specIds.stream().filter(id -> inRange(id, prefix, n, n)).forEach(id -> out.put(id, label));
                }
            }
            if (!ok) {
                unparsed.add(slice + ": " + token);
            }
        }
        return out;
    }

    private static boolean inRange(String id, String prefix, int from, int to) {
        Matcher m = BASE_NUMBER.matcher(id);
        if (!m.find() || !m.group(1).equals(prefix)) {
            return false;
        }
        int n = Integer.parseInt(m.group(2));
        return n >= from && n <= to;
    }

    /** AUTH-06b → AUTH-06. 접미사가 없으면 null */
    static String baseId(String id) {
        Matcher m = BASE_NUMBER.matcher(id);
        if (!m.find()) {
            return null;
        }
        String base = m.group(1) + "-" + m.group(2);
        return base.equals(id) ? null : base;
    }

    static String render(Map<String, SpecCase> spec, Map<String, Set<String>> covered, Map<String, Set<String>> unknown,
            List<String[]> warnings, List<String> unparsed, List<Slice> slices) {
        long deferred = spec.values().stream().filter(SpecCase::deferred).count();
        long withTest = spec.keySet().stream().filter(covered::containsKey).count();
        StringBuilder sb = new StringBuilder();
        sb.append("## TEST_SPEC 추적 (spec-trace)\n\n");
        sb.append("| 명세 ID | 테스트 있음 | 테스트 없음 | 그중 미뤄진 ID | 명세에 없는 테스트 ID |\n|---|---|---|---|---|\n");
        sb.append("| ").append(spec.size()).append(" | ").append(withTest).append(" | ").append(spec.size() - withTest)
                .append(" | ").append(deferred).append(" | ").append(unknown.size()).append(" |\n\n");
        sb.append("완료된 슬라이스: ")
                .append(String.join(", ", slices.stream().filter(Slice::done).map(Slice::name).toList()))
                .append("\n\n");

        sb.append("### 경고: 완료된 슬라이스의 대상인데 테스트가 없는 ID (").append(warnings.size()).append("건)\n\n");
        if (warnings.isEmpty()) {
            sb.append("없음\n\n");
        } else {
            sb.append("| ID | 슬라이스 | 이름표 |\n|---|---|---|\n");
            warnings.forEach(w -> sb.append("| ").append(w[0]).append(" | ").append(w[1]).append(" | ").append(w[2]).append(" |\n"));
            sb.append('\n');
        }

        sb.append("### ROADMAP 대상 테스트 중 해석 못 함\n\n");
        sb.append(unparsed.isEmpty() ? "없음\n\n" : "- " + String.join("\n- ", unparsed) + "\n\n");

        sb.append("<details><summary>명세에 없는 테스트 ID (").append(unknown.size()).append("개)</summary>\n\n");
        sb.append("| ID | 테스트 파일 |\n|---|---|\n");
        unknown.forEach((id, files) -> sb.append("| ").append(id).append(" | ").append(String.join(", ", files)).append(" |\n"));
        sb.append("\n</details>\n\n");

        sb.append("<details><summary>전체 명세 ID (").append(spec.size()).append("개)</summary>\n\n");
        sb.append("| ID | 테스트 | 상태 표시 |\n|---|---|---|\n");
        spec.values().forEach(c -> sb.append("| ").append(c.id()).append(" | ")
                .append(covered.containsKey(c.id()) ? "있음" : "없음").append(" | ").append(c.status()).append(" |\n"));
        sb.append("\n</details>\n");
        return sb.toString();
    }
}
