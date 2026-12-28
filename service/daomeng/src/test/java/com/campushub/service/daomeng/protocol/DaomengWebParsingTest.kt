package com.campushub.service.daomeng.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DaomengWebParsingTest {

    @Test
    fun qrPayload_matchesOfficialFormat() {
        assertEquals(
            """{"qrCode":"https://www.5idream.net/scan_login?securityId=abc123","qrType":"4"}""",
            DaomengWebParsing.qrPayload("https://www.5idream.net/scan_login?securityId=abc123", "4"),
        )
    }

    @Test
    fun parseJsonp_extractsObjectFromCallback() {
        val obj = DaomengWebParsing.parseJsonp("""cb({"code":"500","result":"dummy","msg":"等待"})""")
        assertNotNull(obj)
        assertEquals("500", obj?.get("code")?.toString()?.trim('"'))
        assertNull(DaomengWebParsing.parseJsonp("not json"))
    }

    @Test
    fun parseMyActivities_mapsFieldsAndStatus() {
        val arr = Json.parseToJsonElement(
            """[
              {"id":17654505,"name":"食品科学知识竞赛","status":"6","reviewstatus":"2","address":"线上","startdate":"1764800000000","enddate":"1764900000000","tribename":"校团委"},
              {"id":17654506,"name":"审核中的活动","status":"1","reviewstatus":"7"}
            ]""",
        ).jsonArray
        val list = DaomengWebParsing.parseMyActivities(arr)
        assertEquals(2, list.size)
        assertEquals("17654505", list[0].aid)
        assertEquals("已结束", list[0].statusText)
        assertEquals("校团委", list[0].organizer)
        assertEquals("待校级审核", list[1].statusText)
    }

    @Test
    fun activityDetail_parsesRawWebFields() {
        val raw = """{"id":"123","name":"测试活动","status":"3","startdate":"1798000000000","enddate":"1798010000000","joinstartdate":"1797000000000","joinenddate":"1797900000000","address":"图书馆报告厅","tribename":"校学生会","schoolname":"赤峰大学","collegename":"团委","catalog1name":"思想政治与道德修养","catalog2name":"主题教育活动","activityLabelList":[{"labelname":"第二课堂"}],"joinmaxnum":"50","joinnum":"12","joinmethod":"1","listScore":[{"name":"第二课堂积分","unitcount":"2.0","unit":"积分"}],"content":"<p>请提前十分钟到场</p><p>要求：携带学生证</p>","jointip":"<p>报名后请加群</p>","injoin":"1","signUpId":"s9"}"""
        val d = DaomengWebParsing.parseActivityDetail(Json.parseToJsonElement(raw).jsonObject)
        assertEquals("123", d.aid)
        assertEquals("测试活动", d.name)
        assertEquals("报名中", d.statusText)
        assertEquals("图书馆报告厅", d.address)
        assertEquals("校学生会", d.organizer)
        assertEquals("赤峰大学", d.school)
        assertEquals("团委", d.college)
        assertEquals("思想政治与道德修养 / 主题教育活动", d.category)
        assertEquals("第二课堂", d.labels)
        assertEquals("限 50 人（已报 12）", d.quotaText)
        assertEquals("第二课堂积分 2.0 积分", d.creditText)
        assertEquals("请提前十分钟到场\n要求：携带学生证", d.content)
        assertEquals("报名后请加群", d.joinTip)
        assertEquals(true, d.signedUp)
        assertEquals("s9", d.signUpId)
        org.junit.Assert.assertTrue(d.startTime.isNotBlank() && d.startTime != "暂无")

        val unlimited = DaomengWebParsing.parseActivityDetail(
            Json.parseToJsonElement("""{"id":"2","name":"不限","status":"5","joinmaxnum":"-1","joinnum":"88"}""").jsonObject,
        )
        assertEquals("不限人数（已报 88）", unlimited.quotaText)
        assertEquals(null, unlimited.signedUp)
    }

    @Test
    fun activityDetail_mergesSameCreditItems() {
        val raw = """{"id":"9","name":"积分合并","listScore":[{"name":"学业促进","unitcount":"1.00","unit":"分"},{"name":"学业促进","unitcount":"2.00","unit":"分"},{"name":"学业促进","unitcount":"3.00","unit":"分"}]}"""
        val d = DaomengWebParsing.parseActivityDetail(Json.parseToJsonElement(raw).jsonObject)
        assertEquals("学业促进 1.00/2.00/3.00 分", d.creditText)
    }
}
