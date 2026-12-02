import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * JaCoCo CSV 보고서를 패키지별 줄·분기 커버리지 표로 요약한다 (#24, 커버리지 보고). 기준선은 강제하지 않는다.
 *
 * <p>실행: {@code java scripts/CoverageSummary.java [CSV 경로]} (기본값 build/reports/jacoco/test/jacocoTestReport.csv).
 * {@code $GITHUB_STEP_SUMMARY}가 있으면 그 파일에, 없으면 표준 출력에 쓴다.
 */
public class CoverageSummary {

    /** 한 패키지의 합계: [줄 놓침, 줄 덮음, 분기 놓침, 분기 덮음] */
    private static final int LINE_MISSED = 0;
    private static final int LINE_COVERED = 1;
    private static final int BRANCH_MISSED = 2;
    private static final int BRANCH_COVERED = 3;

    public static void main(String[] args) throws IOException {
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
        Path csv = Path.of(args.length > 0 ? args[0] : "build/reports/jacoco/test/jacocoTestReport.csv");
        if (!Files.exists(csv)) {
            System.out.println("커버리지 보고서가 없습니다: " + csv);
            return;
        }
        List<String> lines = Files.readAllLines(csv, StandardCharsets.UTF_8);
        List<String> header = List.of(lines.getFirst().split(","));
        int pkg = header.indexOf("PACKAGE");
        int lm = header.indexOf("LINE_MISSED");
        int lc = header.indexOf("LINE_COVERED");
        int bm = header.indexOf("BRANCH_MISSED");
        int bc = header.indexOf("BRANCH_COVERED");

        Map<String, long[]> byPackage = new TreeMap<>();
        long[] total = new long[4];
        for (String line : lines.subList(1, lines.size())) {
            String[] c = line.split(",");
            long[] sum = byPackage.computeIfAbsent(c[pkg], k -> new long[4]);
            long[] row = {Long.parseLong(c[lm]), Long.parseLong(c[lc]), Long.parseLong(c[bm]), Long.parseLong(c[bc])};
            for (int i = 0; i < 4; i++) {
                sum[i] += row[i];
                total[i] += row[i];
            }
        }

        StringBuilder sb = new StringBuilder("## 커버리지 (JaCoCo, 참고용)\n\n");
        sb.append("| 패키지 | 줄 | 분기 |\n|---|---|---|\n");
        byPackage.forEach((name, s) -> sb.append("| `").append(name).append("` | ")
                .append(percent(s[LINE_COVERED], s[LINE_MISSED])).append(" | ")
                .append(percent(s[BRANCH_COVERED], s[BRANCH_MISSED])).append(" |\n"));
        sb.append("| **합계** | **").append(percent(total[LINE_COVERED], total[LINE_MISSED])).append("** | **")
                .append(percent(total[BRANCH_COVERED], total[BRANCH_MISSED])).append("** |\n\n");
        sb.append("자세한 보고서는 아티팩트 `coverage-report`에 있다.\n");

        String summary = System.getenv("GITHUB_STEP_SUMMARY");
        if (summary != null && !summary.isBlank()) {
            Files.writeString(Path.of(summary), sb.toString(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            System.out.println("커버리지 요약을 잡 요약에 기록했습니다. 줄 " + percent(total[LINE_COVERED], total[LINE_MISSED]));
        } else {
            System.out.print(sb);
        }
    }

    /** 덮은 수 / 전체. 전체가 0이면 "-"와 함께 개수를 보여 준다 */
    private static String percent(long covered, long missed) {
        long all = covered + missed;
        if (all == 0) {
            return "- (0/0)";
        }
        return String.format("%.1f%% (%d/%d)", covered * 100.0 / all, covered, all);
    }
}
