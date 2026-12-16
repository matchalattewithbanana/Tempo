"""Regression tests for conservative shape migration."""
import tempfile
import unittest
from pathlib import Path

from codemods import shapes_to_roles


class ShapeMigrationTest(unittest.TestCase):
    def convert(self, source, apply=True):
        with tempfile.TemporaryDirectory() as temp:
            file = Path(temp) / "Fixture.kt"
            file.write_text(source, encoding="utf-8")
            stats = shapes_to_roles.convert(file, apply)
            return stats, file.read_text(encoding="utf-8")

    def test_fixed_large_radii_are_not_percentage_pills(self):
        source = """package fixture

val art = RoundedCornerShape(100.dp)
val other = RoundedCornerShape(90.dp)
val pill = RoundedCornerShape(50)
"""
        stats, result = self.convert(source)
        self.assertEqual(stats["pill"], 1)
        self.assertEqual(stats["skip_large_or_art"], 2)
        self.assertIn("RoundedCornerShape(100.dp)", result)
        self.assertIn("RoundedCornerShape(90.dp)", result)
        self.assertIn("val pill = TempoShapes.pill", result)

    def test_composable_role_and_non_composable_skip(self):
        source = """package fixture

@Composable
fun Card() {
    Box(shape = RoundedCornerShape(12.dp))
}

fun helper() {
    val shape = RoundedCornerShape(12.dp)
}
"""
        stats, result = self.convert(source)
        self.assertEqual(stats["theme"], 1)
        self.assertEqual(stats["skip_non_composable"], 1)
        self.assertIn("MaterialTheme.shapes.medium", result)
        self.assertIn("val shape = RoundedCornerShape(12.dp)", result)

    def test_report_is_read_only(self):
        source = "package fixture\nval pill = RoundedCornerShape(50)\n"
        stats, result = self.convert(source, apply=False)
        self.assertEqual(stats["pill"], 1)
        self.assertEqual(result, source)


if __name__ == "__main__":
    unittest.main()
