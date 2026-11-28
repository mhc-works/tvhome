"""tools/channels.py: the parts that decide what gets moved and reported, without a TV.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import contextlib
import io
from pathlib import Path
from unittest import mock
import unittest

from tools import channels


ROOT = Path(__file__).resolve().parents[1]

PAGE = ('<node text="" resource-id="x:id/nav_channel_list_title" selected="false" />'
        '<node index="0" text="1" resource-id="x:id/nav_channel_list_item_NumberTV" selected="true" />'
        '<node index="1" text="Das Erste HD" resource-id="x:id/nav_channel_list_item_NameTV" selected="true" />'
        '<node index="0" text="2" resource-id="x:id/nav_channel_list_item_NumberTV" selected="false" />'
        '<node index="1" text="Tom &amp; Jerry" resource-id="x:id/nav_channel_list_item_NameTV" selected="false" />')


class ChannelsTest(unittest.TestCase):
    def test_the_channel_template_in_the_tree_is_only_an_example(self):
        text = (ROOT / "examples/peaq-ai-pont-de/channels.txt").read_text(encoding="utf-8")
        names = channels.read_template(text)
        self.assertEqual("Das Erste HD", names[0])
        self.assertLessEqual(len(names), 10, "the owner's real order stays in tvs/<name>/config.json")

    def test_a_template_refuses_a_channel_listed_twice(self):
        with self.assertRaises(channels.Stop):
            channels.read_template("# list\nMTV\n\nVOX\nMTV\n")

    def test_rows_of_a_dump(self):
        self.assertEqual([[1, "Das Erste HD", True], [2, "Tom & Jerry", False]], channels.list_rows(PAGE))

    def test_compare(self):
        template = ["Das Erste HD", "ZDF HD", "VOX"]
        self.assertEqual([], channels.compare(template, [(1, "Das Erste HD"), (2, "ZDF HD"), (3, "VOX")]))
        self.assertEqual(["2 ZDF HD: is entry 3 with channel number 9", "3 VOX: missing", "not in the template: MTV"],
                         channels.compare(template, [(1, "Das Erste HD"), (5, "MTV"), (9, "ZDF HD")]))

    def test_compare_reports_a_template_channel_listed_again(self):
        self.assertEqual(["entry 3: A is in the list a second time"],
                         channels.compare(["A", "B"], [(1, "A"), (2, "B"), (3, "A")]))

    def test_focused_text_is_the_entry_under_the_cursor(self):
        menu = ('<node text="Kanaltausch" resource-id="android:id/title" focused="false" />'
                '<node text="" resource-id="" focused="true" />'
                '<node text="Sender verschieben" resource-id="android:id/title" focused="false" />'
                '<node text="Kanal bearbeiten" resource-id="android:id/title" focused="false" />')
        self.assertEqual("Sender verschieben", channels.focused_text(menu))
        self.assertIsNone(channels.focused_text('<node text="x" resource-id="" focused="false" />'))

    def test_candidates_start_at_the_position(self):
        self.assertEqual([3, 4], channels.candidates(["MTV", "VOX", "MTV", "MTV"], "MTV", 2))

    def test_picks(self):
        self.assertEqual({"CNN Int.": 2, "A=B": 1}, channels.parse_picks(["--pick", "CNN Int.=2", "--pick", "A=B=1"]))
        for bad in (["--pick", "MTV=0"], ["--pick", "MTV"], ["--force"]):
            with self.assertRaises(channels.Stop):
                channels.parse_picks(bad)

    def test_ticked_names_the_rows(self):
        dialog = ('<node text="41" resource-id="x:id/channel_info_no" checked="false" selected="false" />'
                  '<node text="RTLup" resource-id="x:id/channel_info_name" checked="false" selected="false" />'
                  '<node text="" resource-id="x:id/channel_info_check" checked="false" selected="false" />'
                  '<node text="42" resource-id="x:id/channel_info_no" checked="false" selected="false" />'
                  '<node text="SAT.1 Gold" resource-id="x:id/channel_info_name" checked="false" selected="true" />'
                  '<node text="" resource-id="x:id/channel_info_check" checked="true" selected="false" />')
        self.assertEqual([42], channels.ticked(dialog))
        self.assertEqual([[41, "RTLup", False], [42, "SAT.1 Gold", True]], channels.move_rows(dialog))

    def test_resync_takes_the_screen_only_for_the_same_channels(self):
        model = ["A", "B", "C", "D"]
        channels.resync(model, [[2, "C", False], [3, "B", False]], "x")
        self.assertEqual(["A", "C", "B", "D"], model)
        for page in ([[2, "C", False], [3, "X", False]], []):
            with self.assertRaises(channels.Stop):
                channels.resync(model, page, "x")

    def test_check_against_a_fake_tv(self):
        favourites = [(n, f"Sender {n}") for n in range(1, 24)]

        class FakeTv:
            """A channel list of ten rows a page; ten presses down turn the page and the end wraps."""
            def __init__(self):
                self.page, self.open = 0, False

            def shell(self, command, read_timeout_s=0):
                if "uiautomator" not in command:
                    if command.count("keyevent 20;") == 10:
                        self.page = (self.page + 1) % 3
                    self.open = "DPAD_CENTER" in command or (self.open and "keyevent 4;" not in command)
                    return ""
                if not self.open:
                    return '<node text="" resource-id="x:id/picture" />'
                rows = favourites[self.page * 10:self.page * 10 + 10]
                return ('<node text="Senderliste - Favoriten1" resource-id="x:id/nav_channel_list_title" />'
                        + "".join(f'<node text="{n}" resource-id="x:id/nav_channel_list_item_NumberTV" />'
                                  f'<node text="{name}" resource-id="x:id/nav_channel_list_item_NameTV" />'
                                  for n, name in rows))

        names = [name for _, name in favourites]
        with contextlib.redirect_stdout(io.StringIO()) as out:
            self.assertEqual(0, channels.check(channels.Tv(FakeTv()), names))
            self.assertEqual(1, channels.check(channels.Tv(FakeTv()), names[:5] + ["VOX"] + names[5:]))
        self.assertIn("identical: 23 channels", out.getvalue())
        self.assertIn("6 VOX: missing", out.getvalue())
        listed = FakeTv()
        listed.open = True
        with self.assertRaisesRegex(channels.Stop, "close it with Back"):
            channels.check(channels.Tv(listed), names)
        # The screen stops answering on the second page: check stops, and closes the list first.
        fake, answer, commands = FakeTv(), FakeTv.shell, []

        def shell(command, read_timeout_s=0):
            commands.append(command)
            return "" if "uiautomator" in command and fake.page else answer(fake, command)

        fake.shell = shell
        with mock.patch("time.sleep"), self.assertRaises(channels.Stop):
            channels.check(channels.Tv(fake), names)
        self.assertEqual("input keyevent 4; sleep 0.5; ", commands[-1])

    def test_goto_types_the_number(self):
        self.assertEqual(["PROG_YELLOW", 0.3, 8, 7, 12, 20, 23, 0.5], channels.goto(105))


if __name__ == "__main__":
    unittest.main()
