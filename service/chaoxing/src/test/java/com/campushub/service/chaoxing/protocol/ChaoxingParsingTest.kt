package com.campushub.service.chaoxing.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChaoxingParsingTest {

    @Test
    fun preSignStatus_readsSignStatusFromHtml() {
        val already = """<script>window.__data = {"primaryAttend": {"status": 1, "id": 123}};</script>"""
        assertEquals(ChaoxingPreSignStatus.ALREADY_SIGNED, ChaoxingParsing.parsePreSignStatus(already))

        val legacy = """<p>signstatus = 0</p>"""
        assertEquals(ChaoxingPreSignStatus.READY, ChaoxingParsing.parsePreSignStatus(legacy))

        assertEquals(
            ChaoxingPreSignStatus.EXPIRED,
            ChaoxingParsing.parsePreSignStatus("<div>同学下次早点哦</div>"),
        )
        assertEquals(
            ChaoxingPreSignStatus.NO_PERMISSION,
            ChaoxingParsing.parsePreSignStatus("<p>校验失败，未查询到活动数据</p>"),
        )
    }

    @Test
    fun activities_keepsOnlySignTypesAndCarriesExt() {
        val body = """
            {
              "result": 1,
              "data": {
                "ext": "{\"foo\":1}",
                "activeList": [
                  {"id": 1001, "type": 2, "otherId": 0, "nameOne": "签到", "startTime": 1790000000000, "endTime": 1790003600000, "status": 1, "userStatus": 0},
                  {"id": 1002, "type": 11, "otherId": 0, "nameOne": "作业", "status": 1, "userStatus": 0},
                  {"id": 1003, "type": 74, "otherId": 4, "nameOne": "12.20", "startTime": 1789000000, "endTime": 1789003000, "status": 2, "userStatus": 1}
                ]
              }
            }
        """.trimIndent()
        val list = ChaoxingParsing.parseActivities(body, "course1", "class1", "高等数学")
        assertNotNull(list)
        assertEquals(2, list!!.size)
        val first = list.first { it.activeId == "1001" }
        assertEquals(ChaoxingSignType.NORMAL, first.signType)
        assertEquals("高等数学", first.courseName)
        assertTrue(first.ongoing)
        assertTrue(first.ext.contains("foo"))
        val second = list.first { it.activeId == "1003" }
        assertEquals("课堂签到", second.title)
        assertEquals(ChaoxingSignType.LOCATION, second.signType)
        assertEquals(1_789_000_000_000L, second.startTime)
        assertFalse(second.ongoing)
    }

    @Test
    fun signOutcome_mapsServerResponses() {
        assertEquals(ChaoxingSignOutcome.Signed, ChaoxingParsing.parseSignOutcome("success"))
        assertEquals(ChaoxingSignOutcome.NeedsCaptcha, ChaoxingParsing.parseSignOutcome("validate_abc"))

        val expired = ChaoxingParsing.parseSignOutcome("success2") as ChaoxingSignOutcome.Failed
        assertEquals(ChaoxingSignFailureCode.EXPIRED, expired.code)

        val already = ChaoxingParsing.parseSignOutcome("您已签到过了") as ChaoxingSignOutcome.Failed
        assertEquals(ChaoxingSignFailureCode.ALREADY_SIGNED, already.code)

        val position = ChaoxingParsing.parseSignOutcome("errorLocation_12.5") as ChaoxingSignOutcome.Failed
        assertEquals(ChaoxingSignFailureCode.WRONG_POSITION, position.code)
        assertTrue(position.message.contains("12.5"))

        val qr = ChaoxingParsing.parseSignOutcome("fail-need-qrcode") as ChaoxingSignOutcome.Failed
        assertEquals(ChaoxingSignFailureCode.QR_EXPIRED, qr.code)

        val env = ChaoxingParsing.parseSignOutcome("签到环境异常，请重新进入签到页") as ChaoxingSignOutcome.Failed
        assertEquals(ChaoxingSignFailureCode.ENVIRONMENT, env.code)

        val face = ChaoxingParsing.parseSignOutcome("faceFail_2") as ChaoxingSignOutcome.Failed
        assertEquals(ChaoxingSignFailureCode.FACE_REQUIRED, face.code)
        assertEquals("活体检测失败", face.message)
    }

    @Test
    fun lessons_parsesSectionTimesAndWeeks() {
        val body = """
            {
              "data": {
                "curriculum": {
                  "firstWeekDate": 1788000000000,
                  "lessonTimeConfigArray": ["08:00-08:45", "08:55-09:40", "10:00-10:45"]
                },
                "lessonArray": [
                  {"name": "高等数学", "dayOfWeek": 1, "beginNumber": 1, "length": 2, "weeks": "1,2,3,4", "teacherName": "张老师", "location": "教A101", "courseId": 11, "classId": 22},
                  {"name": "无节次", "dayOfWeek": 2, "beginNumber": 9, "length": 1, "weeks": "1"}
                ]
              }
            }
        """.trimIndent()
        val table = ChaoxingParsing.parseLessons(body)
        assertNotNull(table)
        assertEquals(1, table!!.lessons.size)
        val lesson = table.lessons.first()
        assertEquals(480, lesson.startMinute)
        assertEquals(580, lesson.endMinute)
        assertEquals(setOf(1, 2, 3, 4), lesson.weeks)
        assertEquals("张老师", lesson.teacher)
        assertNull(ChaoxingParsing.clockMinutes("bad"))
    }

    @Test
    fun activeInfo_parsesFlagsAndUsableLocation() {
        val body = """
            {
              "data": {
                "otherId": "4", "nameOne": "位置签到", "clazzid": "c1", "courseId": "k1",
                "starttime": 1790000000000, "endTime": 1790003600000,
                "ifNeedVCode": 0, "openCheckFaceFlag": 0, "ifopenAddress": 1, "ifphoto": 0,
                "ifrefreshewm": 0, "locationRange": 100,
                "locationLatitude": 42.25, "locationLongitude": 118.87, "numberCount": 4
              }
            }
        """.trimIndent()
        val info = ChaoxingParsing.parseActiveInfo(body)
        assertNotNull(info)
        assertEquals(ChaoxingSignType.LOCATION, info!!.signType)
        assertTrue(info.needLocation)
        assertFalse(info.needCaptcha)
        assertEquals(42.25, info.locationLatitude!!, 1e-6)
        assertEquals(100, info.locationRange)
        assertEquals(4, info.signCodeLength)
    }

    @Test
    fun taskItems_parsesWorkListHtml() {
        val html = """
            <ul class="nav">
              <li onclick="goTask(this);" data="https://mooc1-api.chaoxing.com/mooc-ans/android/mtaskmsgspecial?taskrefId=58824509&msgId=0&type=work" data1="58824509">
                <img src="x.png">
                <div><p>身体素质测试</p><span>待批阅</span></div>
              </li>
              <li onclick="goTask(this);" data="https://mooc1-api.chaoxing.com/mooc-ans/android/mtaskmsgspecial?taskrefId=57857897" data1="57857897">
                <div><p>阶段性考试</p><span>未交</span></div>
              </li>
            </ul>
        """.trimIndent()
        val items = ChaoxingParsing.parseTaskItems(html)
        assertEquals(2, items.size)
        assertEquals("身体素质测试", items[0].title)
        assertEquals("待批阅", items[0].status)
        assertEquals("58824509", items[0].id)
        assertTrue(items[0].detailUrl.contains("taskrefId=58824509"))
        assertEquals("未交", items[1].status)
    }

    @Test
    fun notices_parsesWrappedAndEmptyLists() {
        val body = """
            {"result":1,"data":{"list":[
              {"id":"1001","title":"关于开展期中教学检查的通知","content":"<p>请各位同学…</p>","createTime":1790000000000}
            ]}}
        """.trimIndent()
        val notices = ChaoxingParsing.parseNotices(body)
        assertEquals(1, notices!!.size)
        assertEquals("关于开展期中教学检查的通知", notices[0].title)
        assertEquals("请各位同学…", notices[0].content)

        val empty = ChaoxingParsing.parseNotices("""{"result":1,"data":{"lastPage":1,"pageSize":100}}""")
        assertTrue(empty!!.isEmpty())
    }

    @Test
    fun jwLessons_mergesConsecutivePeriods_andKeepsSplitBlocksSeparate() {
        // 周一第3、4节同一门课（合并为 3-4）；第3节与第5节不连续（分开）；高数单双周文案
        val body = """
            [
              {"kcmc":"大学英语A(Ⅰ)","tmc":"包红玲","croommc":"综合教学楼0405","jxlmc":"崇学楼（综合教学楼）","xingqi":1,"djc":3,"zc":"4-19","zcstr":"4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19","xqmc":"本部","xf":"3","ksxs":"考试","jxbzc":"2026级食品质量与安全班","kcbh":"CD001TB008","jxbid":"j1"},
              {"kcmc":"大学英语A(Ⅰ)","tmc":"包红玲","croommc":"综合教学楼0405","jxlmc":"崇学楼（综合教学楼）","xingqi":1,"djc":4,"zc":"4-19","zcstr":"4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19","xqmc":"本部","xf":"3","ksxs":"考试","jxbzc":"2026级食品质量与安全班","kcbh":"CD001TB008","jxbid":"j1","jxbmc":"同课不同教务班名"},
              {"kcmc":"高等数学C（Ⅰ）","tmc":"季丹丹","croommc":"","jxlmc":"","xingqi":4,"djc":3,"zc":"5-5,7-7,9-9,11-11,13-13,15-15,17-17,19-19","zcstr":"5,7,9,11,13,15,17,19","xqmc":"本部","xf":"3","ksxs":"考试","jxbzc":"2026级食品质量与安全班","kcbh":"CD540ZJ001","jxbid":"j2"},
              {"kcmc":"高等数学C（Ⅰ）","tmc":"季丹丹","croommc":"","jxlmc":"","xingqi":4,"djc":4,"zc":"5-5,7-7,9-9,11-11,13-13,15-15,17-17,19-19","zcstr":"5,7,9,11,13,15,17,19","xqmc":"本部","xf":"3","ksxs":"考试","jxbzc":"2026级食品质量与安全班","kcbh":"CD540ZJ001","jxbid":"j2"},
              {"kcmc":"军事理论","tmc":"李静祎","croommc":"综合教学楼0117","jxlmc":"","xingqi":5,"djc":9,"zc":"4-19","zcstr":"4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19","xqmc":"本部","xf":"2","ksxs":"考查","jxbzc":"","kcbh":"X1","jxbid":"j3"},
              {"kcmc":"军事理论","tmc":"李静祎","croommc":"综合教学楼0117","jxlmc":"","xingqi":5,"djc":10,"zc":"4-19","zcstr":"4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19","xqmc":"本部","xf":"2","ksxs":"考查","jxbzc":"","kcbh":"X1","jxbid":"j3"}
            ]
        """.trimIndent()
        val arr = kotlinx.serialization.json.Json.parseToJsonElement(body) as kotlinx.serialization.json.JsonArray
        val lessons = ChaoxingParsing.parseJwLessons(arr)
        assertEquals(3, lessons.size)
        val english = lessons.first { it.name == "大学英语A(Ⅰ)" }
        assertEquals(1, english.weekday)
        assertEquals(3, english.startPeriod)
        assertEquals(4, english.endPeriod)
        assertEquals("第3-4节", english.periodText)
        assertEquals("综合教学楼0405", english.placeText)
        assertEquals("4-19周", english.weeksText)
        assertEquals("3", english.credits)
        val math = lessons.first { it.name == "高等数学C（Ⅰ）" }
        assertEquals("5,7,…,19周", math.weeksText)
        assertEquals("地点未公布", math.placeText)
        val military = lessons.first { it.name == "军事理论" }
        assertEquals(9, military.startPeriod)
        assertEquals(10, military.endPeriod)
    }

    @Test
    fun parseWeekNumbers_handlesListRangeAndFallsBackToEveryWeek() {
        assertEquals(
            (4..19).toList(),
            ChaoxingParsing.parseWeekNumbers("4-19", "4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19"),
        )
        assertEquals(listOf(5, 7, 9, 11), ChaoxingParsing.parseWeekNumbers("5,7,9,11", ""))
        assertEquals(listOf(5, 7, 9, 11), ChaoxingParsing.parseWeekNumbers("", "5,7,9,11"))
        assertEquals((4..19).toList(), ChaoxingParsing.parseWeekNumbers("4-19", ""))
        assertEquals(emptyList<Int>(), ChaoxingParsing.parseWeekNumbers("", ""))
        // 周次未知时按每周都显示，避免接口字段变化导致漏课
        val unknown = ChaoxingParsing.parseJwLessons(
            kotlinx.serialization.json.Json.parseToJsonElement(
                """[{"kcmc":"测试课","xingqi":1,"djc":1,"zc":"","zcstr":"","croommc":"A101"}]""",
            ).let { it as kotlinx.serialization.json.JsonArray },
        ).single()
        assertTrue(unknown.activeInWeek(1))
        assertTrue(unknown.weekNumbers.isEmpty())
        val odd = ChaoxingParsing.parseJwLessons(
            kotlinx.serialization.json.Json.parseToJsonElement(
                """[{"kcmc":"单周课","xingqi":3,"djc":3,"zc":"5-5,7-7,9-9","zcstr":"5,7,9"}]""",
            ).let { it as kotlinx.serialization.json.JsonArray },
        ).single()
        assertTrue(odd.activeInWeek(7))
        assertFalse(odd.activeInWeek(8))
        assertEquals(listOf(5, 7, 9), odd.weekNumbers)
    }

    @Test
    fun jwWeeksText_handlesSingleAndIrregularWeeks() {
        assertEquals("第17周", ChaoxingParsing.jwWeeksText("17", "17"))
        assertEquals("4-19周", ChaoxingParsing.jwWeeksText("4-19", "4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19"))
        assertEquals("5,7,11周", ChaoxingParsing.jwWeeksText("5,7,11", "5,7,11"))
        assertEquals("", ChaoxingParsing.jwWeeksText("", ""))
    }

    @Test
    fun eveningCheck_parsesOutOfWindowMessage() {
        val body = """{"success":false,"code":20001,"message":"未到查寝时间（2026-12-26 22:30--2026-12-26 23:30）","data":{}}"""
        val check = ChaoxingParsing.parseEveningCheck(body)!!
        assertFalse(check.inWindow)
        assertEquals("22:30–23:30", check.windowText)
        assertTrue(check.message.contains("未到查寝时间"))
    }

    @Test
    fun eveningCheck_parsesInWindowBatchAndResult() {
        val body = """{"success":true,"message":"成功","data":{"cqrq":"2026-12-26","batch":{"id":"pc1","ldId":"l1","cwId":"c1","xsId":"x1","bqfs":"1","cqjssj":"23:30","wgjssj":"23:59","qdwz":"[{\"lng\":118.914344,\"lat\":42.24285,\"range\":200}]","pzyq":"{\"status\":\"0\",\"rules\":[]}"},"result":null}}"""
        val check = ChaoxingParsing.parseEveningCheck(body)!!
        assertTrue(check.inWindow)
        assertEquals("2026-12-26", check.date)
        assertEquals("pc1", check.batchId)
        assertEquals("1", check.checkMode)
        assertEquals("23:30", check.normalEnd)
        assertEquals("23:59", check.lateEnd)
        assertEquals("0", check.photoStatus)
        assertEquals(1, check.ranges.size)
        assertEquals(200.0, check.ranges[0].radius, 0.001)
        assertFalse(check.alreadyChecked)

        val done = """{"success":true,"data":{"cqrq":"2026-12-26","batch":{"id":"pc1","bqfs":"1"},"result":{"jg":"1","sj":"2026-12-26 22:35:00","pcId":"pc1"}}}"""
        val checked = ChaoxingParsing.parseEveningCheck(done)!!
        assertTrue(checked.alreadyChecked)
        assertEquals("今日已完成在寝签到", checked.resultText)
        assertEquals("2026-12-26 22:35:00", checked.resultTime)
    }

    @Test
    fun parseWorkPage_extractsDoHomeWorkAndSummary() {
        val html = """
            <script>function jump(){ var url = location.origin + _CP_ + '/work/phone/doHomeWork?courseId=270652203&workId=59948198&enc=3936cd97&keyboardDisplayRequiresUserAction=1' + '&' + ios; }</script>
            <div class="zwork_info"><p>共包含1道题目，其中简答题1道。</p></div>
            <input onclick="jump()" type="button" value="开始答题" />
        """.trimIndent()
        val page = ChaoxingParsing.parseWorkPage(html)!!
        assertEquals("/work/phone/doHomeWork?courseId=270652203&workId=59948198&enc=3936cd97&keyboardDisplayRequiresUserAction=1", page.doHomeWorkPath)
        assertEquals("共包含1道题目，其中简答题1道。", page.summary)
        assertEquals("", page.tip)

        val done = ChaoxingParsing.parseWorkPage("<div>查看作业</div>")!!
        assertEquals("", done.doHomeWorkPath)
        assertTrue(done.tip.contains("已提交"))
    }

    @Test
    fun parseWorkDetail_readsSubjectiveQuestionAndHiddenFields() {
        val item = ChaoxingTaskItem(id = "59948198", title = "AutoTestWork", status = "未交", detailUrl = "https://mooc1-api.chaoxing.com/mooc-ans/android/mtaskmsgspecial?taskrefId=59948198")
        val html = """
            <input type="hidden" id="workRelationAnswerId" name="workRelationAnswerId" value="56109841"/>
            <input type="hidden" id="uploadEnc" value="upenc123"/>
            <input type="hidden" id="uploadUid" value="100000001"/>
            <input type="hidden" id="currentTime" value="1798277148448"/>
            <input type="hidden" id="enc" name="enc" value="enc123"/>
            <input type="hidden" id="encWork" name="encWork" value="work123"/>
            <input type="hidden" id="source" name="source" value="0"/>
            <input type="hidden" id="vx" name="vx" value="0" />
            <input type="hidden" id="courseId" name="courseId" value="270652203"/>
            <input type="hidden" id="workRelationId" name="workRelationId" value="59948198" />
            <input type="hidden" id="classId" name="classId" value="162944748" />
            <input type="hidden" id="workTimesEnc" name="workTimesEnc" value="" />
            <div class="pad30"><div><span class="focusSpan" aria-label="1. 简答题"></span><h2 class="titType" aria-hidden="true">1. 简答题</h2></div>
            <div class="ans-cc timuStyle fontLabel workWrap" ><span aria-label="题干"></span><p>Write OK to finish.<br></p></div><div id="redioContent"></div></div>
            <input type="hidden" name="answer406029806" id="answerEditor" value='' class="answerInput" />
            <input type="hidden" id="isAccessibleCustomFid" name="isAccessibleCustomFid" value="0">
            <input type="hidden" name="type406029806" value="4"/>
            <input type="hidden" name="score406029806" value="100.0"/>
            <input type="hidden" name="questionId" id="questionId" value="406029806"/>
            <input type="hidden" name="index" id="index" value="0"/>
        """.trimIndent()
        val d = ChaoxingParsing.parseWorkDetail(html, item, "https://mooc1-api.chaoxing.com/mooc-ans/work/phone/doHomeWork?x=1")!!
        assertEquals("59948198", d.workId)
        assertEquals(1, d.questions.size)
        val q = d.questions[0]
        assertEquals("406029806", q.id)
        assertEquals("4", q.typeCode)
        assertEquals("简答题", q.typeLabel)
        assertEquals("Write OK to finish.", q.content)
        assertEquals("100.0", q.score)
        assertEquals("56109841", d.hidden["workRelationAnswerId"])
        assertEquals("enc123", d.hidden["enc"])
        assertEquals("work123", d.hidden["encWork"])
        assertEquals("upenc123", d.hidden["uploadEnc"])
        assertEquals("100000001", d.hidden["uploadUid"])
        assertEquals("1798277148448", d.hidden["currentTime"])
        assertTrue(d.canSubmitText)
        assertEquals("", d.hint)
    }

    @Test
    fun parseWorkDetail_parsesSingleChoiceOptions() {
        val item = ChaoxingTaskItem(id = "1", title = "单选题", status = "未交", detailUrl = "https://x")
        val html = """
            <input type="hidden" name="workRelationAnswerId" value="9"/>
            <input type="hidden" name="enc" value="e"/><input type="hidden" name="encWork" value="w"/>
            <input type="hidden" name="questionId" id="questionId" value="406029809"/>
            <input type="hidden" name="index" id="index" value="0"/>
            <h2 class="titType">1. 单选题</h2><div class="ans-cc timuStyle"><span aria-label="题干"></span><p>1+1=?</p></div>
            <span data="answer406029809" class="choose check" aria-label="选项A.1" orichoice="A">A</span> <div aria-hidden="true" id="A" class="centerSpan workWrap">1</div>
            <span data="answer406029809" class="choose check" aria-label="选项B.2" orichoice="B">B</span> <div aria-hidden="true" id="B" class="centerSpan workWrap">2</div>
            <input type="hidden" name="type406029809" value="0"/><input type="hidden" name="score406029809" value="25.0"/>
        """.trimIndent()
        val d = ChaoxingParsing.parseWorkDetail(html, item, "https://x")!!
        val q = d.questions[0]
        assertEquals("0", q.typeCode)
        assertEquals("单选题", q.typeLabel)
        assertEquals(2, q.options.size)
        assertEquals("A", q.options[0].value)
        assertEquals("1", q.options[0].text)
        assertEquals("B", q.options[1].value)
        assertEquals("2", q.options[1].text)
        assertEquals("0", q.index.toString())
        assertTrue(q.isObjective)
        assertFalse(q.isMulti)
        assertTrue(d.canSubmitText)
    }

    @Test
    fun parseWorkDetail_parsesMultiChoiceAndJudge() {
        val item = ChaoxingTaskItem(id = "2", title = "多选判断", status = "未交", detailUrl = "https://x")
        val multiHtml = """
            <input type="hidden" name="workRelationAnswerId" value="9"/><input type="hidden" name="enc" value="e"/><input type="hidden" name="encWork" value="w"/>
            <input type="hidden" name="questionId" value="406029810"/><input type="hidden" name="index" value="1"/>
            <h2 class="titType">2. 多选题</h2><div class="ans-cc"><p>Select even numbers.</p></div>
            <span data="406029810" class="dxcheck" aria-label="选项A.2" orichoice="A">A</span> <div class="centerSpan workWrap">2</div>
            <span data="406029810" class="dxcheck" aria-label="选项B.3" orichoice="B">B</span> <div class="centerSpan workWrap">3</div>
            <span data="406029810" class="dxcheck" aria-label="选项C.4" orichoice="C">C</span> <div class="centerSpan workWrap">4</div>
            <input type="hidden" name="answers406029810" value=""/><input type="hidden" name="type406029810" value="1"/>
        """.trimIndent()
        val multi = ChaoxingParsing.parseWorkDetail(multiHtml, item, "https://x")!!.questions[0]
        assertEquals("1", multi.typeCode)
        assertTrue(multi.isMulti)
        assertEquals(listOf("A", "B", "C"), multi.options.map { it.value })
        assertEquals(listOf("2", "3", "4"), multi.options.map { it.text })

        val judgeHtml = """
            <input type="hidden" name="workRelationAnswerId" value="9"/><input type="hidden" name="enc" value="e"/><input type="hidden" name="encWork" value="w"/>
            <input type="hidden" name="questionId" value="406029811"/><input type="hidden" name="index" value="2"/>
            <h2 class="titType">3. 判断题</h2><div class="ans-cc"><p>The sky is blue.</p></div>
            <div class="clearfix Answer"><span data="true" class="check fl" aria-label="A.对">A</span><p class="fl">对</p></div>
            <div class="clearfix Answer"><span data="false" class="check fl" aria-label="B.错">B</span><p class="fl">错</p></div>
            <input type="hidden" name="answer406029811" value=""/><input type="hidden" name="type406029811" value="3"/>
        """.trimIndent()
        val judge = ChaoxingParsing.parseWorkDetail(judgeHtml, item, "https://x")!!.questions[0]
        assertEquals("3", judge.typeCode)
        assertFalse(judge.isMulti)
        assertEquals(listOf("true", "false"), judge.options.map { it.value })
        assertEquals(listOf("对", "错"), judge.options.map { it.text })
    }

    @Test
    fun parseWorkDetail_parsesFillBlanks() {
        val item = ChaoxingTaskItem(id = "3", title = "填空题", status = "未交", detailUrl = "https://x")
        val html = """
            <input type="hidden" name="workRelationAnswerId" value="9"/><input type="hidden" name="enc" value="e"/><input type="hidden" name="encWork" value="w"/>
            <input type="hidden" name="questionId" value="406029813"/><input type="hidden" name="index" value="0"/>
            <h2 class="titType">1. 填空题</h2><div class="ans-cc"><p>1+1=___, 2+2=___</p></div>
            <textarea name="answer4060298131" id="answer4060298131" style="display:none;"></textarea>
            <textarea name="answer4060298132" id="answer4060298132" style="display:none;"></textarea>
            <input type="hidden" name="type406029813" value="2"/><input type="hidden" name="blankNum406029813" value="1,2,"/>
        """.trimIndent()
        val q = ChaoxingParsing.parseWorkDetail(html, item, "https://x")!!.questions[0]
        assertEquals("2", q.typeCode)
        assertTrue(q.isFill)
        assertEquals(listOf(1, 2), q.blanks)
    }

    @Test
    fun parseWorkDetail_marksUnknownTypeUnsupported_andParsesTotal() {
        val item = ChaoxingTaskItem(id = "4", title = "未知题型", status = "未交", detailUrl = "https://x")
        val html = """
            <input type="hidden" name="workRelationAnswerId" value="9"/><input type="hidden" name="enc" value="e"/><input type="hidden" name="encWork" value="w"/>
            <input type="hidden" name="questionId" value="123"/><input type="hidden" name="index" value="0"/>
            <h2 class="titType">1. 连线题</h2><div class="ans-cc"><p>连线</p></div>
            <input type="hidden" name="type123" value="9"/>
            <b aria-hidden="true">2/4</b>答题卡
        """.trimIndent()
        val d = ChaoxingParsing.parseWorkDetail(html, item, "https://x")!!
        assertFalse(d.canSubmitText)
        assertTrue(d.hint.contains("连线题"))
        assertEquals(4, ChaoxingParsing.parseWorkTotal(html))
        assertEquals(1, ChaoxingParsing.parseWorkTotal("<p>no progress</p>"))
    }
}
