/**
 * ArchUnit 규칙의 위반 예시 (#24, CI-02). {@code com.back} 밖에 두어 Spring 컴포넌트·엔티티·매퍼 스캔에 잡히지 않게 한다.
 * 하위 패키지 {@code archNN}마다 해당 규칙을 어기는 클래스와 지키는 클래스를 둔다.
 */
package archfixture;
