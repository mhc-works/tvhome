"""A test that loads a tool in this process gets that tool's own neighbours.

Python keeps one module per name for the whole run: `import tvtarget` returns whichever tools/ folder was
imported first, so a test that copies tools into a temp tree would read the real repository's, and only when
another test ran before it. `own_tools(folder)` hides the cached neighbours for the length of the block, puts
`folder` first on the path, and restores both after.

    with own_tools(tree / "tools"):
        spec.loader.exec_module(module)     # and every call that imports a neighbour when it runs
"""
import contextlib
from pathlib import Path
import sys
from unittest import mock


@contextlib.contextmanager
def own_tools(folder):
    folder = Path(folder)
    with mock.patch.dict(sys.modules), mock.patch.object(sys, "path", [str(folder), *sys.path]):
        for neighbour in folder.glob("*.py"):
            sys.modules.pop(neighbour.stem, None)
        yield
