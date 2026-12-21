package com.ljq.nursing.modules.sheetassessment.api.dto

import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Validation
import kotlin.annotation.AnnotationRetention.RUNTIME
import kotlin.annotation.AnnotationTarget.CLASS

interface SheetAssessmentSubSheetsRequest {
	val subSheets: Map<String, List<SheetAssessmentChildRecordRequest>>?
}

@Target(CLASS)
@Retention(RUNTIME)
@Constraint(validatedBy = [SheetAssessmentSubSheetsValidator::class])
annotation class SheetAssessmentSubSheetsValid(
	val message: String = "子文书入参不合法",
	val groups: Array<kotlin.reflect.KClass<*>> = [],
	val payload: Array<kotlin.reflect.KClass<out Any>> = [],
)

class SheetAssessmentSubSheetsValidator : ConstraintValidator<SheetAssessmentSubSheetsValid, SheetAssessmentSubSheetsRequest> {
	override fun isValid(value: SheetAssessmentSubSheetsRequest?, context: ConstraintValidatorContext): Boolean {
		if (value == null) return true
		context.disableDefaultConstraintViolation()
		var valid = true
		value.subSheets?.forEach { (itemCode, children) ->
			children.forEachIndexed { index, child ->
				childValidator.validate(child).forEach { violation ->
					valid = false
					context.buildConstraintViolationWithTemplate(violation.message)
						.addPropertyNode("subSheets")
						.addPropertyNode(itemCode)
						.addPropertyNode("[$index]")
						.addPropertyNode(violation.propertyPath.toString())
						.addConstraintViolation()
				}
			}
		}
		return valid
	}

	private companion object {
		val factory = Validation.buildDefaultValidatorFactory()
		val childValidator = factory.validator
	}
}
