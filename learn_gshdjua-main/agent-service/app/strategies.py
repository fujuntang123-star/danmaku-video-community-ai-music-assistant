from dataclasses import dataclass
import re

@dataclass(frozen=True)
class StrategyDecision:
    """保存策略分类结果和分类原因。"""

    # direct 表示单步请求，react 表示可能需要多轮工具协作。
    selected: str

    # 使用稳定的原因代码，便于后续记录和排查策略选择。
    reason: str

@dataclass(frozen=True)
class DirectToolPlan:
    """保存 direct 策略为一次简单请求选定的工具和参数。"""

    # 要执行的工具名称，必须与 Agent 注册的工具名称一致。
    tool: str

    # 调用工具时使用的参数。
    arguments: dict
class StrategyRouter:
    """根据用户请求的复杂程度选择 Agent 执行策略。"""
    _ADD_TO_PLAYLIST_REQUEST = re.compile(
        r"(?:请)?把《([^《》\r\n]{1,100})》加入歌单「([^「」\r\n]{1,80})」[。！!]?"
    )
    _FAVORITE_REQUEST = re.compile(
        r"(?:请)?(?:收藏|取消收藏)《([^《》\r\n]{1,100})》[。！!]?"
    )
    _DELETE_PLAYLIST_REQUEST = re.compile(
        r"(?:请)?删除歌单「([^「」\r\n]{1,80})」[。！!]?"
    )
    _RENAME_PLAYLIST_REQUEST = re.compile(
        r"(?:请)?把歌单「([^「」\r\n]{1,80})」重命名为「([^「」\r\n]{1,80})」[。！!]?"
    )
    _REMOVE_FROM_PLAYLIST_REQUEST = re.compile(
        r"(?:请)?把《([^《》\r\n]{1,100})》从歌单「([^「」\r\n]{1,80})」移除[。！!]?"
    )
    # 这些表达通常意味着请求包含先后步骤、综合比较或多个目标。
    _COMPLEX_WORDS = (
        "比较",
        "对比",
        "综合",
        "分别",
        "先",
        "然后",
        "再根据",
        "同时",
        "并且",
        "分析",
        "结合",
    )

    # 将常见请求归为几类意图，用于识别一个问题是否需要多个工具。
    _INTENT_GROUPS = (
        ("推荐", "安利", "听什么", "推荐几首"),
        ("收藏", "我收藏的"),
        ("歌单", "playlist"),
        ("轻快", "治愈", "舒缓", "雨夜", "通勤", "睡前"),
        ("歌手", "类型", "曲风", "出处", "详情", "介绍"),
    )

    @staticmethod
    def _requested_count(message: str, default: int) -> int:
        """读取用户要求的歌曲数量，并限制单次结果最多 20 首。"""

        # 先读取阿拉伯数字形式，例如“推荐 3 首热门歌曲”。
        # 歌曲数量常用“首”，歌单数量常用“个”。
        digit_match = re.search(r"(?<!\d)(\d{1,2})\s*(?:首|个)", message)
        if digit_match:
            return max(1, min(20, int(digit_match.group(1))))

        # 再处理常见中文数字，例如“三首热门歌曲”。
        chinese_counts = {
            "一": 1,
            "两": 2,
            "二": 2,
            "三": 3,
            "四": 4,
            "五": 5,
            "六": 6,
            "七": 7,
            "八": 8,
            "九": 9,
            "十": 10,
        }

        for chinese_number, count in chinese_counts.items():
            # 同时识别“三首歌曲”和“两个歌单”这样的中文数量。
            if (
                    chinese_number + "首" in message
                    or chinese_number + "个" in message
            ):
                return count

        # 用户没有指定数量时使用该工具原有的默认值。
        return default

    @staticmethod
    def hybrid_recommendation_limit(message: str) -> int:
        """按原项目的推荐规则读取歌曲数量，默认 5 首、最多 12 首。"""
        request = re.sub(r"《[^《》]*》", "", message)
        digits = re.search(r"([0-9]+)\s*首", request)
        if digits:
            count = digits.group(1).lstrip("0") or "0"
            return 12 if len(count) > 2 else max(1, min(12, int(count)))

        numerals = ("一", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二")
        chinese = re.search(r"([零一二两三四五六七八九十百千万]+)\s*首", request)
        if chinese:
            numeral = chinese.group(1)
            if numeral == "两":
                return 2
            if numeral in numerals:
                return numerals.index(numeral) + 1
        return 5

    @staticmethod
    def hybrid_required_source(message: str) -> str:
        match = re.search(
            r"(?:出处\s*[为是]|出自|来自)\s*"
            r'(?:《([^《》\r\n]{1,200})》|“([^“”\r\n]{1,200})”|'
            r'「([^「」\r\n]{1,200})」|"([^"\r\n]{1,200})"|'
            r'([^《》“”「」"，,。！？!?；;\r\n]{1,200}?)(?=\s*的\s*(?:歌曲|音乐|歌)))',
            message,
        )
        return next((part.strip() for part in match.groups() if part), "") if match else ""

    def _is_hybrid_request(self, message: str) -> bool:
        """判断请求是否同时包含明确关键词和场景听感条件。"""

        normalized_message = (message or "").strip().lower()

        # 混合检索只针对带有场景、情绪或听感描述的推荐请求。
        mood_words = (
            "轻快", "轻松", "治愈", "舒缓", "欢快", "热血",
            "伤感", "悲伤", "安静", "雨夜", "通勤", "学习",
            "睡前", "氛围", "类似", "相似",
        )
        recommend_words = (
            "推荐", "安利", "听什么", "听啥", "来几首", "来点",
        )

        # 明确歌名可从书名号识别，音乐类型则检查常见曲风词。
        quoted_song = re.search(r"《([^《》]+)》", message or "")
        explicit_terms = (
            "歌手", "类型", "曲风", "民谣", "流行", "摇滚",
            "爵士", "古典", "电子", "嘻哈", "动漫", "轻音乐",
            "原声", "游戏",
        )
        has_explicit_condition = (
                quoted_song is not None
                or bool(self.hybrid_required_source(message))
                or any(term in normalized_message for term in explicit_terms)
        )

        # 明确详情请求仍应查单曲详情，不进入候选歌曲融合检索。
        detail_words = ("详情", "详细信息", "歌曲信息", "歌曲介绍")
        is_detail_request = any(
            word in normalized_message
            for word in detail_words
        )

        return (
                any(word in normalized_message for word in recommend_words)
                and any(word in normalized_message for word in mood_words)
                and has_explicit_condition
                and not is_detail_request
        )

    _GENRE_TAG = r"(?:流行|摇滚|电子|嘻哈|r&b|民谣|爵士|古典|原声|轻音乐|动漫|游戏)"
    _GENRE_SEPARATOR = r"\s*(?:、|以及|和|与|\+|＋)\s*"

    def hybrid_required_genres(self, message: str) -> list[str]:
        """读取混合推荐中明确要求的曲风标签。"""
        request = re.sub(r'《[^》]*》|“[^”]*”|「[^」]*」|"[^"]*"', " ", message).lower()
        request = re.sub(r"(?:动画|番剧)(?=\s*(?:类型|曲风|风格|音乐|歌曲))", "动漫", request)
        request = re.sub(r"游戏(?!\s*(?:类型|曲风|风格|音乐|歌曲))", " ", request)
        # 任选一种曲风时，不能按「全部匹配」处理。
        if re.search(rf"{self._GENRE_TAG}.*?(?:或|还是).*?{self._GENRE_TAG}", request):
            return []

        genres = []
        for clause in re.split(r"[，,。；;！？!?]", request):
            positive = re.split(r"不要|不想听|不听|排除|避开", clause, maxsplit=1)[0]
            genres.extend(re.findall(self._GENRE_TAG, positive))
        return list(dict.fromkeys(genres))

    _LIBRARY_GENRE_SUMMARY = re.compile(
        r"(?:请\s*)?(?:帮我\s*)?(?:查询|查看|统计|列出)?\s*"
        r"(?:本地)?歌库(?:里|中)?(?:的)?\s*(?:目前|现在)?\s*"
        r"(?:(?:有|包含)\s*(?:哪些|什么|几种|多少种|几类|多少类)\s*)?"
        r"(?:音乐类型|歌曲类型|曲风|类型|风格)"
        r"(?:\s*[，,]?\s*(?:有哪些|有什么|有几种|有几类|各有多少首|各有几首))?"
        r"\s*[。！？!?]?"
    )
    _COLLECTION_COUNT_QUERY = re.compile(
        r"(?:请\s*)?(?:帮我\s*)?(?:查询|查看|列出)?\s*"
        r"(?:(?:本地)?歌库(?:里|中)?\s*)?(?:有哪些|有什么|有)?\s*"
        r"收藏(?:次数|数|量)\s*(?:是|为|等于|=|＝)\s*(?P<count>[0-9]{1,10})\s*"
        r"(?:次\s*)?(?:的\s*)?(?:歌曲|歌)\s*(?:有哪些|有什么)?[。！？!?]?"
    )

    _LIBRARY_QUERY = re.compile(
        rf"(?:请\s*)?(?:帮我\s*)?(?:查看|查询|列出)?\s*"
        rf"(?:本地)?歌库(?:里|中)?(?:的)?\s*"
        rf"(?:目前|现在)?\s*(?:一共|总共)?\s*"
        rf"(?:收录了|有)?\s*(?:哪些|什么|多少首|几首)?\s*"
        rf"(?:(?:同时属于\s*)?"
        rf"(?P<genres>{_GENRE_TAG}(?:{_GENRE_SEPARATOR}{_GENRE_TAG}){{0,3}})"
        rf"\s*(?:类型|曲风|风格)?\s*(?:的\s*)?)?"
        rf"(?:歌曲|音乐|歌)\s*(?:有哪些|有多少首|有几首)?[。！!？?]?"
    )
    _RELAXED_ANIME_REQUEST = re.compile(
        r"(?:请\s*)?(?:给我\s*)?(?:推荐|安利)\s*"
        r"(?:(?P<count>[0-9]{1,2}|[一二两三四五六七八九十几])\s*首\s*)?"
        r"(?:适合\s*)?轻松\s*(?:时听|听)?\s*(?:的\s*)?"
        r"(?:动漫|动画|番剧)\s*(?:类型)?\s*(?:的\s*)?(?:歌曲|音乐|歌)"
        r"\s*[。！？!?]?"
    )

    _ALTERNATIVE_MOOD_REQUEST = re.compile(
        r"(?:请\s*)?(?:帮我\s*)?(?:再推荐|再来|换一些|换点|换一批|推荐(?:一些)?(?:别的|其他))\s*"
        r"(?:(?P<count>[0-9]{1,2}|[一二两三四五六七八九十几])\s*首\s*)?"
        r"(?P<mood>(?:适合\s*)?(?:轻松|治愈|舒缓|欢快|热血|伤感|悲伤|安静|学习|通勤|睡前)"
        r"\s*(?:时听|听)?\s*(?:的\s*)?(?:歌曲|音乐|歌))\s*[。！？!?]?"
    )

    _FAVORITE_GENRE_QUERY = re.compile(
        rf"(?:请\s*)?(?:帮我\s*)?(?:查看|查询|列出)?\s*"
        rf"(?:我的收藏(?:夹)?(?:里|中)?|我收藏的)\s*"
        rf"(?:有多少首|有几首|有哪些|有)?\s*(?:同时属于\s*)?"
        rf"(?P<genres>{_GENRE_TAG}(?:{_GENRE_SEPARATOR}{_GENRE_TAG}){{0,3}})"
        rf"\s*(?:类型|曲风|风格)?\s*(?:的\s*)?(?:歌曲|音乐|歌)"
        rf"\s*(?:有哪些|有多少首|有几首)?[。！!？?]?"
    )
    _GENRE_RECOMMENDATION = re.compile(
        rf"(?:请\s*)?(?:给我\s*)?(?:推荐|安利)\s*"
        rf"(?:[0-9]{{1,2}}\s*首|[一二两三四五六七八九十几]\s*首)?\s*"
        rf"(?:同时属于\s*)?"
        rf"(?P<genres>{_GENRE_TAG}(?:{_GENRE_SEPARATOR}{_GENRE_TAG}){{0,3}})"
        rf"\s*(?:类型|曲风|风格)?(?:的)?\s*(?:歌曲|音乐|歌|乐曲|乐)?[。！!？?]?"
    )

    _SIMILAR_RECOMMENDATION = re.compile(
        r"(?:请\s*)?(?:给我\s*)?(?:推荐|安利)\s*"
        r"(?:(?P<count>[0-9]{1,2}|[一二两三四五六七八九十几])\s*首\s*)?"
        r"(?:(?:和|与|跟)\s*《(?P<compared>[^《》\r\n]{1,100})》\s*(?:相似|类似)"
        r"|(?:相似于|类似于?)\s*《(?P<reference>[^《》\r\n]{1,100})》)"
        r"\s*(?:的\s*)?(?:歌曲|音乐|歌)[。！!？?]?"
    )
    _SONG_EXISTENCE_QUERY = re.compile(
        r"(?:请\s*)?(?:问一下|帮我查一下)?\s*"
        r"(?:本地|(?:本地)?歌库(?:里|中)?)\s*"
        r"(?:是否收录了?|收录了?|有没有|有)\s*"
        r"《(?P<name>[^《》\r\n]{1,200})》\s*(?:这首歌|这首歌曲)?"
        r"(?:吗|呢)?[。！？!?]?"
    )
    _SINGER_QUERY = re.compile(
        r"(?:请\s*)?(?:帮我\s*)?(?:查询|查看|列出)?\s*"
        r"(?:本地|(?:本地)?歌库(?:里|中)?)\s*(?:有哪些|有什么|收录了哪些)?\s*"
        r"(?:歌手\s*)?[「《](?P<name>[^「」《》\r\n]{1,200})[」》]\s*"
        r"(?:演唱|唱)\s*的\s*(?:歌曲|歌)\s*(?:有哪些|有什么)?[。！？!?]?"
    )

    _SOURCE_QUERY = re.compile(
        r"(?:请\s*)?(?:帮我\s*)?"
        r"(?:(?:从|在)?(?:本地)?歌库(?:里|中)?\s*)?"
        r"(?:查询|查找|搜索|找一下|列出|有哪些|收录了哪些)?\s*"
        r"(?:出自|来自|出处为|出处是)\s*《(?P<source>[^《》\r\n]{1,200})》"
        r"\s*(?:的\s*)?(?:歌曲|歌|音乐)\s*(?:有哪些)?[。！!？?]?"
    )

    def _genre_plan(self, message: str) -> DirectToolPlan | None:
        match = self._GENRE_RECOMMENDATION.fullmatch(message)
        if match is None:
            return None
        genres = list(dict.fromkeys(re.split(self._GENRE_SEPARATOR, match["genres"])))
        return DirectToolPlan(
            tool="recommend_songs",
            arguments={"limit": self._requested_count(message, default=5), "genres": genres},
        )

    def plan_direct(self, message: str) -> DirectToolPlan | None:
        """为明确的只读收藏查询生成固定工具计划。"""
        request = (message or "").strip()
        favorite_request = self._FAVORITE_REQUEST.fullmatch(request)
        if favorite_request and favorite_request.group(1).strip():
            return DirectToolPlan(
                tool="song_search",
                arguments={"query": favorite_request.group(1).strip(), "limit": 5},
            )
        name_request = (
                self._RENAME_PLAYLIST_REQUEST.fullmatch(request)
                or self._DELETE_PLAYLIST_REQUEST.fullmatch(request)
        )
        if name_request and name_request.group(1).strip():
            return DirectToolPlan(
                tool="playlist_search",
                arguments={"query": name_request.group(1).strip(), "limit": 5},
            )
        playlist_request = (
                self._ADD_TO_PLAYLIST_REQUEST.fullmatch(request)
                or self._REMOVE_FROM_PLAYLIST_REQUEST.fullmatch(request)
        )
        if playlist_request and playlist_request.group(1).strip():
            return DirectToolPlan(
                tool="song_search",
                arguments={"query": playlist_request.group(1).strip(), "limit": 5},
            )

        for pattern, field in (
            (self._SONG_EXISTENCE_QUERY, "song_name"),
            (self._SINGER_QUERY, "singer"),
        ):
            entity = pattern.fullmatch(request)
            if entity and entity["name"].strip():
                return DirectToolPlan(
                    tool="song_search",
                    arguments={"query": entity["name"].strip(), "limit": 6, "match_field": field},
                )

        source_request = self._SOURCE_QUERY.fullmatch(request)
        if source_request:
            source = source_request["source"].strip()
            if source:
                return DirectToolPlan(
                    tool="song_search",
                    arguments={"query": source, "limit": 6, "source_only": True},
                )

        similar_request = self._SIMILAR_RECOMMENDATION.fullmatch(request)
        if similar_request:
            seed = (similar_request["compared"] or similar_request["reference"]).strip()
            if seed:
                count = self._requested_count(f"{similar_request['count']}首", default=5)
                return DirectToolPlan(
                    tool="recommend_songs",
                    arguments={"limit": count, "seed_song_name": seed},
                )

        # 统一大小写并去除首尾空格，避免英文大小写影响匹配。
        normalized_message = (message or "").strip().lower()
        if self._LIBRARY_GENRE_SUMMARY.fullmatch(normalized_message):
            return DirectToolPlan(
                tool="library_search",
                arguments={"genre_summary": True},
            )
        collection_query = self._COLLECTION_COUNT_QUERY.fullmatch(normalized_message)
        if collection_query:
            return DirectToolPlan(
                tool="library_search",
                arguments={"collection_count": int(collection_query["count"]), "limit": 6},
            )

        library_query = self._LIBRARY_QUERY.fullmatch(normalized_message)
        if library_query:
            tags = library_query["genres"]
            genres = list(dict.fromkeys(re.split(self._GENRE_SEPARATOR, tags))) if tags else []
            return DirectToolPlan(
                tool="library_search",
                arguments={"genres": genres, "limit": 6},
            )

        favorite_genre_query = self._FAVORITE_GENRE_QUERY.fullmatch(normalized_message)
        if favorite_genre_query:
            genres = list(dict.fromkeys(
                re.split(self._GENRE_SEPARATOR, favorite_genre_query["genres"])
            ))
            return DirectToolPlan(
                tool="favorite_search",
                arguments={"genres": genres, "limit": 6},
            )

        genre_plan = self._genre_plan(normalized_message)
        if genre_plan is not None:
            return genre_plan
        relaxed_anime = self._RELAXED_ANIME_REQUEST.fullmatch(request)
        if relaxed_anime:
            return DirectToolPlan(
                tool="recommend_songs",
                arguments={
                    "limit": self._requested_count(f"{relaxed_anime['count']}首", default=3),
                    "relaxed_anime": True,
                },
            )

        alternative = self._ALTERNATIVE_MOOD_REQUEST.fullmatch(request)
        if alternative:
            return DirectToolPlan(
                tool="song_semantic_search",
                arguments={
                    "query": alternative["mood"],
                    "top_k": self._requested_count(f"{alternative['count']}首", default=3),
                },
            )

        # 混合检索请求交给模型选择 hybrid_song_search，
        # 不让单独的关键词或语义计划提前截走。
        if self._is_hybrid_request(message):
            return None
        # 这些表达属于查询用户收藏，不代表要修改收藏数据。
        favorite_query_phrases = (
            "我的收藏",
            "我收藏的",
            "收藏了哪些",
            "收藏了什么",
            "查看收藏",
            "查询收藏",
            "收藏列表",
        )

        # 遇到写操作表达时不生成查询计划，避免把修改请求误作查询。
        favorite_write_phrases = (
            "帮我收藏",
            "请收藏",
            "收藏一下",
            "加入收藏",
            "添加收藏",
            "取消收藏",
            "删除收藏",
            "移出收藏",
        )

        # 只有明确的收藏查询请求才固定路由到 favorite_search。
        is_favorite_query = any(
            phrase in normalized_message
            for phrase in favorite_query_phrases
        )
        is_favorite_write = any(
            phrase in normalized_message
            for phrase in favorite_write_phrases
        )

        if is_favorite_query and not is_favorite_write:
            return DirectToolPlan(
                tool="favorite_search",
                arguments={
                    "query": None,
                    # 收藏查询默认最多返回 10 首，也接受用户指定数量。
                    "limit": self._requested_count(normalized_message, default=10),
                },
            )

        # 识别只读的个人歌单查询，不将创建或修改歌单的请求当作查询。
        playlist_query_phrases = (
            "我的歌单",
            "我创建的歌单",
            "查询我的歌单",
            "查看我的歌单",
            "我有哪些歌单",
            "歌单列表",
        )

        # 这些表达表示用户想修改歌单，继续交由现有流程处理。
        playlist_write_phrases = (
            "创建歌单",
            "新建歌单",
            "添加歌曲到歌单",
            "把歌曲加入歌单",
            "删除歌单",
            "修改歌单",
        )

        # 只在明确查询个人歌单且没有写操作表达时生成直接计划。
        is_playlist_query = any(
            phrase in normalized_message
            for phrase in playlist_query_phrases
        )
        is_playlist_write = any(
            phrase in normalized_message
            for phrase in playlist_write_phrases
        )

        if is_playlist_query and not is_playlist_write:
            return DirectToolPlan(
                tool="playlist_search",
                arguments={
                    "query": None,
                    # 歌单列表默认最多返回 10 个，也接受用户指定数量。
                "limit": self._requested_count(normalized_message, default=10),
                },
            )

        # 这些表达表示用户想查看按收藏热度排序的歌曲。
        popular_song_phrases = (
            "热门歌曲",
            "热门歌",
            "最受欢迎",
            "收藏最多",
            "最高收藏",
        )

        # 只读热门查询可直接使用 song_recommend 工具。
        is_popular_song_query = any(
            phrase in normalized_message
            for phrase in popular_song_phrases
        )

        if is_popular_song_query:
            return DirectToolPlan(
                tool="song_recommend",
                arguments={
                    # 使用用户指定的首数，未指定时默认 5 首。
                    "limit": self._requested_count(normalized_message, default=5),
                },
            )

        # 这些明确表达要求根据当前用户偏好进行推荐。
        personalized_recommend_phrases = (
            "个性化推荐",
            "根据我的偏好推荐",
            "按我的喜好推荐",
            "根据我的听歌偏好推荐",
            "推荐我喜欢的歌曲",
        )

        # 用户个性化推荐使用 recommend_songs，由后端身份上下文确定用户。
        is_personalized_recommend = any(
            phrase in normalized_message
            for phrase in personalized_recommend_phrases
        )

        if is_personalized_recommend:
            return DirectToolPlan(
                tool="recommend_songs",
                arguments={
                    # 支持用户指定数量，默认返回 5 首。
                    "limit": self._requested_count(normalized_message, default=5),
                },
            )
        # 只有用户明确提供歌曲 ID 并询问详情时，才使用固定详情查询。
        detail_request_phrases = (
            "详情",
            "详细信息",
            "歌曲信息",
            "歌曲介绍",
        )

        # 从“歌曲 ID 2”“ID:2”或“编号 2”这类表达中提取数字 ID。
        song_id_match = re.search(
            r"(?:歌曲\s*)?(?:id|编号)\s*[:：]?\s*(\d+)",
            normalized_message,
        )

        is_detail_request = any(
            phrase in normalized_message
            for phrase in detail_request_phrases
        )

        # 从书名号中提取用户明确指定的歌曲名，保留原始大小写。
        quoted_song_match = re.search(
            r"《([^《》]+)》",
            message or "",
        )

        # 明确歌名加详情意图时，按歌名调用单曲详情工具。
        if (
                quoted_song_match
                and quoted_song_match.group(1).strip()
                and is_detail_request
        ):
            return DirectToolPlan(
                tool="song_detail",
                arguments={
                    "query": quoted_song_match.group(1).strip(),
                },
            )

        if song_id_match and is_detail_request:
            return DirectToolPlan(
                tool="song_detail",
                arguments={
                    "audio_id": int(song_id_match.group(1)),
                },
            )

        # 详情查询已在上方处理；这里只识别明确的歌曲搜索请求。
        song_search_phrases = (
            "搜索",
            "查找",
            "查询",
            "找一下",
            "搜一下",
        )

        is_song_search = any(
            phrase in normalized_message
            for phrase in song_search_phrases
        )

        if (
                quoted_song_match
                and quoted_song_match.group(1).strip()
                and len(quoted_song_match.group(1).strip()) <= 200
                and is_song_search
                and not is_detail_request
        ):
            return DirectToolPlan(
                tool="song_search",
                arguments={
                    "query": quoted_song_match.group(1).strip(),
                    "limit": self._requested_count(normalized_message, default=5),
                },
            )

        # 场景和情绪描述适合走 RAG 语义检索，而不是歌名关键词匹配。
        mood_words = (
            "轻快", "轻松", "治愈", "舒缓", "欢快", "热血",
            "伤感", "悲伤", "安静", "雨夜", "通勤", "学习",
            "睡前", "氛围", "类似", "相似",
        )
        recommend_words = (
            "推荐", "安利", "听什么", "听啥", "来几首", "来点",
        )

        # 只有同时出现推荐意图和场景/听感描述时，才固定走语义检索。
        is_mood_recommendation = (
                any(word in normalized_message for word in mood_words)
                and any(word in normalized_message for word in recommend_words)
        )

        if is_mood_recommendation:
            return DirectToolPlan(
                tool="song_semantic_search",
                arguments={
                    # 将用户原始描述交给 RAG，保留中文和完整场景信息。
                    "query": message.strip(),
                    # 未指定数量时使用 RAG 工具默认值 3 首。
                    "top_k": self._requested_count(normalized_message, default=3),
                },
            )

        # 其他未覆盖的请求继续交由模型判断工具。
        return None
    def select(self, message: str) -> StrategyDecision:
        """将单一目标请求归为 direct，多目标或复杂请求归为 react。"""

        # 去掉首尾空白并统一英文大小写，避免格式差异影响规则判断。
        normalized_message = (message or "").strip().lower()

        # 空请求按单步处理，具体的空消息错误仍由聊天接口负责校验。
        if not normalized_message:
            return StrategyDecision(
                selected="direct",
                reason="empty_message",
            )
        if self._ADD_TO_PLAYLIST_REQUEST.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="playlist_add")
        if self._REMOVE_FROM_PLAYLIST_REQUEST.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="playlist_remove")
        if self._RENAME_PLAYLIST_REQUEST.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="playlist_rename")
        if self._DELETE_PLAYLIST_REQUEST.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="playlist_delete")
        if self._FAVORITE_REQUEST.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="favorite_change")
        if self._LIBRARY_GENRE_SUMMARY.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="library_genre_summary")
        if self._COLLECTION_COUNT_QUERY.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="library_collection_count_query")

        if self._LIBRARY_QUERY.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="library_query")

        if self._FAVORITE_GENRE_QUERY.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="favorite_genre_query")
        if (
            self._SONG_EXISTENCE_QUERY.fullmatch(normalized_message)
            or self._SINGER_QUERY.fullmatch(normalized_message)
        ):
            return StrategyDecision(selected="direct", reason="local_song_entity_query")

        if self._SOURCE_QUERY.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="song_source_query")

        if self._SIMILAR_RECOMMENDATION.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="similar_song_recommendation")

        is_playlist_creation = (
            "歌单" in normalized_message
            and any(
                word in normalized_message
                for word in ("创建", "新建", "建一个", "建个", "生成")
            )
        )
        if is_playlist_creation:
            return StrategyDecision(
                selected="react",
                reason="playlist_creation",
            )
        if self._RELAXED_ANIME_REQUEST.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="relaxed_anime_recommendation")

        if self._ALTERNATIVE_MOOD_REQUEST.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="alternative_mood_recommendation")

        if self._GENRE_RECOMMENDATION.fullmatch(normalized_message):
            return StrategyDecision(selected="direct", reason="genre_recommendation")

        # 出现明确的组合或分析表达时，优先允许 Agent 多轮处理。
        if any(word in normalized_message for word in self._COMPLEX_WORDS):
            return StrategyDecision(
                selected="react",
                reason="complex_request",
            )
        # 混合推荐仍按单步处理，但使用独立原因码，
        # 让日志能区分混合检索和纯语义检索。
        if self._is_hybrid_request(message):
            return StrategyDecision(
                selected="direct",
                reason="hybrid_recommendation",
            )



        # 统计请求覆盖了几类不同意图，例如“查收藏并推荐”涉及两类。
        matched_groups = sum(
            any(word in normalized_message for word in group)
            for group in self._INTENT_GROUPS
        )

        # “推荐 + 场景/听感”本身只需要一次语义检索，不按多个工具意图处理。
        recommend_group = self._INTENT_GROUPS[0]
        mood_group = self._INTENT_GROUPS[3]
        other_tool_groups = (
            self._INTENT_GROUPS[1],
            self._INTENT_GROUPS[2],
            self._INTENT_GROUPS[4],
        )

        is_single_mood_recommendation = (
                any(word in normalized_message for word in recommend_group)
                and any(word in normalized_message for word in mood_group)
                and not any(
            word in normalized_message
            for group in other_tool_groups
            for word in group
        )
        )

        if is_single_mood_recommendation:
            return StrategyDecision(
                selected="direct",
                reason="semantic_recommendation",
            )

        # 多类意图可能需要依次调用不同工具，因此选择 ReAct 流程。
        if matched_groups >= 2:
            return StrategyDecision(
                selected="react",
                reason="multiple_intents",
            )

        # 单一目标留给现有单次模型和工具调用流程处理。
        return StrategyDecision(
            selected="direct",
            reason="single_step_request",
        )


# 创建共享路由器，后续由 LangGraph 节点调用。
strategy_router = StrategyRouter()