"""Dated archive enrichment. Only fetch known public article URLs."""
import re,datetime as dt,html,json,time
from pathlib import Path
from urllib.request import Request,urlopen
from urllib.parse import quote
from collections import Counter

def get(url):
    with urlopen(Request(url,headers={'User-Agent':'MorningRadio/1.5'}),timeout=6) as r:
        return r.read(1500000).decode('utf8','replace')

def plain(t):return ' '.join(html.unescape(re.sub('<[^>]*>','',t)).split())

def archive(d,source):
    if source=='IT之家':
        text=get(f'https://www.ithome.com/list/{d}.html')
        rows=re.findall(r'<a class="t" href="(https://www\.ithome\.com/[0-9/]+\.htm)"[^>]*>(.*?)</a>\s*<i>'+str(d)+r' (\d\d:\d\d)',text)
    else:
        text=get('https://www.chinanews.com.cn/scroll-news/'+d.strftime('%Y/%m%d')+'/news.shtml')
        rows=[('https://www.chinanews.com.cn'+url,t,clock) for url,t,clock in re.findall(r'<a href="(/[a-z]+/'+d.strftime('%Y/%m-%d')+r'/\d+.shtml)">(.*?)</a></div><div class="dd_time">.{5} (\d\d:\d\d)',text)]
    for url,title,clock in rows:
        title=plain(title)
        if re.search('元起|领券|立减|优惠|省钱|抽奖|早报|折扣|直降|汇总|预告|→|低至|限时|合集',title):continue
        if re.search('人工智能|大模型|智能体|OpenAI|大语言|语音模型|AI|DeepSeek|智算|Gemini|GPT|Anthropic',title,re.I):category='AI'
        elif re.search('央行|美股|资本市场|金融|银行|加息|外汇|利率|投资|证券|融资|上市|人民币|股票|股市|经济|债券|贸易|黄金|保险|消费|基金|股价|财报|收入|营收',title):category='金融'
        elif re.search('华为|芯片|半导体|科技|机器人|航天|火箭|卫星|计算|太空|英伟达|光刻|量子|能源|电池|自动驾驶|天文|通信|苹果|手机|微软|无人机|智驾|互联网|SpaceX',title,re.I):category='科技'
        else:continue
        yield dict(title=title,url=url,date=str(d)+'T'+clock+':00+08:00',category=category,source=source,summary='')

def supplement(d,items,fetch,save,grams):
    dest=Path('cache/'+str(d)+'.json')
    for source in ['IT之家','中国新闻网']:
        try:
            for x in archive(d,source):items.setdefault(x['url'],x)
        except Exception:print('archive unavailable',source,flush=True)
    save(dest,list(items.values()))
    for k,terms in {'AI':['人工智能合作组织 OR 大模型 OR 人工智能制造','英伟达 AI OR OpenAI OR AI模型','AI OR 模型 OR 人工智能产业','OpenAI OR Anthropic OR artificial intelligence'], '金融':['保险 OR 消费投诉 OR 金融监管 OR 银行','美联储 OR 股市 OR 美元 OR 日本央行','黄金 OR 上证 OR 证券 OR 人民币','interest rates OR bank OR stocks'], '科技':['商业航天 OR 机器人 OR 新能源 OR 半导体','芯片 OR 英伟达 OR 美光 OR 存储','航天 OR 卫星 OR 量子 OR 火箭','Nvidia OR space OR Micron OR semiconductor']}.items():
        for idx,q in enumerate(terms):
            locale='en-US&gl=US&ceid=US:en' if idx==3 else 'zh-CN&gl=CN&ceid=CN:zh-Hans'
            url='https://news.google.com/rss/search?q='+quote(f'{q} after:{d-dt.timedelta(days=1)} before:{d}')+'&hl='+locale
            try:
                for x in fetch('Google新闻',url,d,k):items.setdefault(x['url'],x)
            except Exception:pass
    save(dest,list(items.values()))
    grams_by=[(x['source'],grams(x['title'])) for x in items.values()]
    def score(x):
        g=grams(x['title'])
        return max((len(g&b)/max(8,min(len(g),len(b))) for s,b in grams_by if s!=x['source']),default=0)
    for k in ('AI','金融','科技'):
        candidates=[x for x in items.values() if x['category']==k and re.fullmatch(r'https://(?:www\.ithome\.com/[0-9/]+\.htm|www\.chinanews\.com\.cn/[a-z]+/[0-9/-]+\.shtml)',x['url'])]
        for x in sorted(candidates,key=score,reverse=True)[:16]:
            if len(x['summary'])>=250:continue
            try:
                data=get(x['url'])
                paras=[plain(t) for t in re.findall(r'<p(?:\s[^>]*)?>(.*?)</p>',data,re.S)]
                x['summary']=' '.join(t for t in paras if len(t)>22 and not re.search('广告声明|免责声明|版权|本站|订阅|责任编辑',t))[:950]
            except Exception:pass
        print(k,len(candidates),sum(len(x['summary'])>150 for x in candidates),flush=True)
        save(dest,list(items.values()))
