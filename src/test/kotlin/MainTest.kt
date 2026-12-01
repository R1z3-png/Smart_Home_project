import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream

class MainTest {
    @Test
    fun `application prints the sample greeting and numbers`() {
        val output = ByteArrayOutputStream()
        val original = System.out
        try {
            System.setOut(PrintStream(output))
            main()
        } finally {
            System.setOut(original)
        }
        assertEquals(listOf("Hello, Kotlin!") + (1..5).map { "i = $it" }, output.toString().trimEnd().lines())
    }
}
