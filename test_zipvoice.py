import datetime as dt
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import speech
import zipvoice as z

class Offline(unittest.TestCase):
    def test_cache(self):
        with tempfile.TemporaryDirectory() as tmp, patch.object(speech,'ROOT',Path(tmp)):
            cache=Path(tmp)/'cache'
            cache.mkdir()
            day=dt.datetime.now(dt.timezone(dt.timedelta(hours=8))).date()-dt.timedelta(days=1)
            rev='1'*20
            issue=dict(date=str(day),revision=rev,mode='测试',complete=True,
                       items=[dict(category='科技',title='新稿',summary='测试。')])
            (cache/f'issue-{day}.json').write_text(json.dumps(issue))
            self.assertEqual(speech.manage('voice-status',True),'VOICE3')
            self.assertEqual(speech.annotate(issue)['segments'],[])
            data=b'ID3'+bytes(600)
            with patch.object(z,'load') as load,patch.object(z,'render',side_effect=[data,ValueError(),data,data]):
                z.run()
                self.assertEqual(speech.annotate(issue)['segments'],[0,2])
                self.assertEqual(speech.segment(f'audio {rev} 3 2'),data)
                self.assertIsNone(speech.segment(f'audio {rev} 3 1'))
                z.run()
                z.run()
                self.assertEqual(load.call_count,2)
            self.assertEqual(speech.manage('voice-use 0',True),'VOICE0')
            self.assertEqual(speech.selected(),'0')
            self.assertEqual(speech.manage('voice-use 3',False),'DENIED')
            self.assertEqual(speech.manage('voice-use 3',True),'VOICE3')
