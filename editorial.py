import re,json,time,hashlib
from pathlib import Path

def han(s):return len(re.findall('[\u3400-\u9fff]',s))
def stats(items):
    result={}
    for k in ('AI','金融','科技'):
        rows=[r for r in items if r['category']==k]
        result[k]=dict(items=len(rows),body=sum(bool(r['summary']) for r in rows),han=sum(han(r['title']+r['summary']) for r in rows),summaryHan=sum(han(r['summary']) for r in rows))
    return result

def issue(d,items,verified):
    numbers=stats(items)
    n=sum(r['han'] for r in numbers.values())
    complete=verified and all(r['body']==8 for r in numbers.values()) and n>=4500 and all(han(x['summary'])>=155 for x in items)
    mode=('完整稿 · 双轮复核' if complete else '部分稿 · 双轮复核') if verified else '仅标题 · 未复核'
    return dict(date=str(d),mode=mode,items=items,stats=numbers,han=n,complete=complete,revision=hashlib.sha256(json.dumps(items,ensure_ascii=False).encode()).hexdigest()[:20])

def produce(groups,key,ask,checked,same_story,topics,existing=()):
    result=[]
    used={link['url'] for item in existing if han(item['summary'])>=170 for link in item['links']}
    for k in topics:
        pool=[r for r in groups if r[0]['category']==k and (len(r)>1 or len(r[0]['summary'])>150)][:45]
        data=[[i,[{a:x[a] for a in ('source','title','summary')} for x in r[:5]]] for i,r in enumerate(pool)]
        count=0
        for row in existing:
            if row['category']==k and han(row['summary'])>=170:
                result.append(row);count+=1
        if not pool:continue
        for attempt in range(2):
            if count==8:break
            avoid=[x['title'] for x in result]
            prompt=f"""为晨间广播写作，合排国内国际{k}，按报道广度和重要性选{min(11,10-count)}个不同事件供筛选。不要重复已选事件。优先有正文的权威信源，核对同组是否同一事件，至少两个独立来源支持核心事实，排除同源转载，跨组请标also。仅写两家均支持的具体事实，避免数字和型号，无法证实的删去。每条标题约16个汉字，summary务必写成五至七个完整口语句，目标195至210个中文汉字（不含标点），不可只概括标题。先说发生了什么并说明消息出处和不确定性，再解释具体机制、背景，用通俗例子解释影响、限制与后续观察点。禁止编造来源之间的分歧，禁止使用明年、后年等相对日期。背景可解释稳定的通用专业知识，不引入材料外新闻事实。分析必须明确是条件推理，禁止当成既成事实。语言自然具体，避免套话和虚构。"""
            try:
                draft=ask(key,prompt,dict(evidence=data,avoid=avoid))
                rows=ask(key,prompt+' 现在作为复核编辑，对照原始证据逐条核对草稿。仅保留草稿中经交叉验证的事件，修正错误和单源细节，拒绝拼接无关报道。过短的稿件通过解释术语、机制、影响边界扩充至约200个汉字，勿缩写。保留证据组编号。',dict(evidence=data,draft=draft,avoid=avoid))
                if not isinstance(rows,list):raise ValueError()
            except Exception as exc:
                print(k,'generation error',type(exc).__name__,flush=True)
                if attempt==0:time.sleep(3)
                continue
            accepted=[]
            for item in rows:
                if not isinstance(item,dict):continue
                i=item.get('id')
                if type(i)!=int or not 0<=i<len(pool):continue
                if not any(isinstance(x,dict) and x.get('id')==i for x in draft):continue
                refs={}
                for group in [i]+(item.get('also') if isinstance(item.get('also'),list) else []):
                    if type(group)==int and 0<=group<len(pool):
                        for x in pool[group][:5]:refs.setdefault(x['source'],x)
                evidence=list(refs.values())[:6]
                t,s=item.get('title'),item.get('summary')
                if not isinstance(t,str) or not isinstance(s,str):continue
                t,s=t.strip(),s.strip()
                if len(evidence)<2 or not han(t) or han(s)<155 or han(s)>270 or len(t+s)>400 or not checked(t,s,evidence):continue
                links=[dict(name=x['source'],url=x['url']) for x in evidence]
                accepted.append(dict(title=t,summary=s,category=k,links=links))
            for row in sorted(accepted,key=lambda r:abs(han(r['summary'])-194)):
                if any(link['url'] in used for link in row['links']):continue
                if any(same_story(row['title'],x['title']) or {y['url'] for y in x['links']}&{y['url'] for y in row['links']} for x in result):continue
                result.append(row);count+=1
                used.update(y['url'] for y in row['links'])
                if count==8:break
            print(k,'round',attempt+1,'draft',len(draft),'review',len(rows),'accepted',count,flush=True)
    return result
