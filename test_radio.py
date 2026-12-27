import unittest
from unittest.mock import patch
import io
import collections
import urllib.error
import radio as r

class TestRadio(unittest.TestCase):
    def test_date(self):
        xml='<rss><channel>'+''.join('<item><title>新闻标题内容足够长</title><link>https://example.org/%s</link><pubDate>%s</pubDate></item>'%(i,t) for i,t in enumerate(['17 Dec 2026 15:59:59 GMT','17 Dec 2026 16:00:00 GMT','18 Dec 2026 15:59:59 GMT','18 Dec 2026 16:00:00 GMT']))+'</channel></rss>'
        with patch.object(r,'urlopen',return_value=io.BytesIO(xml.encode())):
            self.assertEqual([x['url'][-1] for x in r.fetch('source','https://example.org',r.dt.date(2026,12,18))],['1','2'])
    def test_group(self):
        self.assertFalse(r.same_story('The Snap Specs are a disaster','Japan lifts interest rate to record high'))
        self.assertTrue(r.same_story('美联储“点阵图”或迎改革','“点阵图”可能被什么取代'))
    def test_editor(self):
        pool=[[dict(source=name,url='https://example.org/'+name,category='金融',title='收入增长5%',summary='测试材料'*42) ] for name in ('甲','乙')]
        for title,n in [('收入增长5%',1),('收入增长6%',0),('收入增长5亿',0)]:
            with patch.object(r,'ask',return_value=[dict(id=0,also=[1],title=title,summary='两家报道均提及增长。'*20)]) as mock:
                self.assertEqual(len(r.edition(pool,'fake')),n)
                self.assertEqual(mock.call_count,4)  # draft + review, then fill missing slots once
    def test_live(self):
        base='http://127.0.0.1:18705/'
        day=str(r.today()-r.DAY)
        auth={'Authorization':'Bearer '+r.Path('token').read_text().strip()}
        for path,h,status in [(day,{},401),(day,{'Authorization':'Bearer invalid'},401),('../token',auth,400),('2000-01-01',auth,404)]:
            with self.assertRaises(urllib.error.HTTPError) as e:r.urlopen(r.Request(base+path,headers=h),timeout=5)
            self.assertEqual(e.exception.code,status)
        with r.urlopen(r.Request(base+day,headers=auth),timeout=5) as f:j=r.json.load(f)
        self.assertEqual(j['date'],day)
        counts=collections.Counter(x['category'] for x in j['items'])
        print(j['date'],j['mode'],counts)
        self.assertTrue(0<len(j['items'])<=24 and max(counts.values())<=8)
        self.assertEqual(j['han'],sum(r.editorial.han(x['title']+x['summary']) for x in j['items']))
        if j['complete']:
            self.assertEqual(counts,dict.fromkeys(r.topics,8))
            self.assertGreaterEqual(j['han'],4500)
            self.assertTrue(all(r.editorial.han(x['summary'])>=155 and len(x['links'])>=2 for x in j['items']))
        raw={x['url']:x for x in r.read(r.Path('cache/'+day+'.json'))}
        urls=[l['url'] for x in j['items'] for l in x['links']]
        self.assertEqual(len(urls),len(set(urls)))
        for url in urls:self.assertEqual(str(r.dt.datetime.fromisoformat(raw[url]['date']).astimezone(r.BJ).date()),day)
        print(len(raw),'candidates',len(urls),'links')
if __name__=='__main__':unittest.main()
