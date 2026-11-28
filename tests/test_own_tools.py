"""own_tools: a tool loaded from a temp tree imports that tree's neighbour, whatever an earlier test cached.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import importlib.util
from pathlib import Path
import sys
import tempfile
import types
import unittest
from unittest import mock

from own_tools import own_tools


class OwnToolsTest(unittest.TestCase):
    def test_the_trees_own_neighbour_wins_and_the_cache_comes_back(self):
        cached = types.ModuleType("neighbour_of_a_tool")
        cached.VALUE = "cached by an earlier test"
        with tempfile.TemporaryDirectory() as tmp, mock.patch.dict(sys.modules, {cached.__name__: cached}):
            folder = Path(tmp)
            (folder / "neighbour_of_a_tool.py").write_text('VALUE = "this tree"\n')
            (folder / "tool.py").write_text("def value():\n    import neighbour_of_a_tool\n"
                                            "    return neighbour_of_a_tool.VALUE\n")
            spec = importlib.util.spec_from_file_location("a_tool_under_test", folder / "tool.py")
            tool = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(tool)
            self.assertEqual("cached by an earlier test", tool.value(), "without the helper: the hazard")
            with own_tools(folder):
                self.assertEqual("this tree", tool.value())
            self.assertIs(cached, sys.modules[cached.__name__])
            self.assertNotIn(str(folder), sys.path)


if __name__ == "__main__":
    unittest.main()
