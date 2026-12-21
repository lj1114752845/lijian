package com.ljq.nursing.modules.qc.domain

import com.ljq.nursing.common.exception.BizException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Year
import java.time.YearMonth
import java.time.format.DateTimeParseException
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

/**
 * 解析周期粒度 + period_key → 半开区间 [from, to)。
 * key 格式：周 YYYY-Www；月 YYYY-MM；季 YYYY-Qn；年 YYYY。
 */
data class QcKpiPeriodRange(
	val type: QcKpiPeriodType,
	val key: String,
	val from: LocalDate,
	val to: LocalDate,
) {
	companion object {
		private val WEEK_KEY = Regex("^(\\d{4})-W(\\d{2})$")
		private val QUARTER_KEY = Regex("^(\\d{4})-Q([1-4])$")
		private val YEAR_KEY = Regex("^(\\d{4})$")

		fun parse(typeRaw: String?, keyRaw: String?): QcKpiPeriodRange {
			val type = QcKpiPeriodType.fromCode(typeRaw)
				?: throw BizException.badRequest("周期粒度须为 WEEK/MONTH/QUARTER/YEAR")
			val key = keyRaw?.trim().orEmpty()
			if (key.isEmpty()) throw BizException.badRequest("请填写周期键")
			return when (type) {
				QcKpiPeriodType.WEEK -> parseWeek(key)
				QcKpiPeriodType.MONTH -> parseMonth(key)
				QcKpiPeriodType.QUARTER -> parseQuarter(key)
				QcKpiPeriodType.YEAR -> parseYear(key)
			}
		}

		fun ofMonth(ym: YearMonth): QcKpiPeriodRange {
			val from = ym.atDay(1)
			return QcKpiPeriodRange(QcKpiPeriodType.MONTH, ym.toString(), from, ym.plusMonths(1).atDay(1))
		}

		private fun parseWeek(key: String): QcKpiPeriodRange {
			val m = WEEK_KEY.matchEntire(key)
				?: throw BizException.badRequest("周周期格式应为 YYYY-Www（ISO 周）")
			val year = m.groupValues[1].toInt()
			val week = m.groupValues[2].toInt()
			if (week !in 1..53) throw BizException.badRequest("周序号须为 01–53")
			val from = LocalDate.of(year, 1, 4)
				.with(WeekFields.ISO.weekOfWeekBasedYear(), week.toLong())
				.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
			val to = from.plusWeeks(1)
			val normalized = String.format("%04d-W%02d", year, week)
			// 超出当年 ISO 周数（如 52 周年份的 W53）会被 Java 静默滚到下一年，
			// 造成键与区间不一致；回推周键校验，不一致即拒绝。
			if (weekKeyOf(from) != normalized) {
				throw BizException.badRequest("周周期 $normalized 不存在（$year 年无第 $week 周）")
			}
			return QcKpiPeriodRange(QcKpiPeriodType.WEEK, normalized, from, to)
		}

		private fun parseMonth(key: String): QcKpiPeriodRange {
			val ym = try {
				YearMonth.parse(key)
			} catch (_: DateTimeParseException) {
				throw BizException.badRequest("月周期格式应为 YYYY-MM")
			}
			return ofMonth(ym)
		}

		private fun parseQuarter(key: String): QcKpiPeriodRange {
			val m = QUARTER_KEY.matchEntire(key.uppercase())
				?: throw BizException.badRequest("季周期格式应为 YYYY-Qn")
			val year = m.groupValues[1].toInt()
			val q = m.groupValues[2].toInt()
			val startMonth = (q - 1) * 3 + 1
			val from = LocalDate.of(year, startMonth, 1)
			val to = from.plusMonths(3)
			return QcKpiPeriodRange(QcKpiPeriodType.QUARTER, String.format("%04d-Q%d", year, q), from, to)
		}

		private fun parseYear(key: String): QcKpiPeriodRange {
			if (!YEAR_KEY.matches(key)) throw BizException.badRequest("年周期格式应为 YYYY")
			val year = Year.parse(key)
			val from = year.atDay(1)
			return QcKpiPeriodRange(QcKpiPeriodType.YEAR, year.toString(), from, year.plusYears(1).atDay(1))
		}

		/** 由日历日推导当前 ISO 周键。 */
		fun weekKeyOf(date: LocalDate): String {
			val week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
			val weekYear = date.get(IsoFields.WEEK_BASED_YEAR)
			return String.format("%04d-W%02d", weekYear, week)
		}

		fun quarterKeyOf(date: LocalDate): String {
			val q = (date.monthValue - 1) / 3 + 1
			return String.format("%04d-Q%d", date.year, q)
		}
	}
}
