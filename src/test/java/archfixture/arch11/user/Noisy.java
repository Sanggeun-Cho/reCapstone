package archfixture.arch11.user;

/** ARCH-11 위반: System.out과 printStackTrace */
public class Noisy {
    void run() {
        System.out.println("x");
        new RuntimeException().printStackTrace();
    }
}
