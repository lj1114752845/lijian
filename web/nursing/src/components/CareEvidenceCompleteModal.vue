<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { NModal, NScrollbar, useMessage } from 'naive-ui'
import { SheetForm } from '@sheet/dom-gui'
import type { SheetFormHost } from '@sheet/dom-gui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import '@sheet/dom-gui/style.css'

import type { NurseTaskItem } from '../api/nurseTasks'
import { completeNurseTask } from '../api/nurseTasks'
import { ApiError } from '../api/http'
import {
	careEvidenceKey,
	parseCareEvidenceConfig,
	parseCareEvidenceConfigForView,
	parseCareEvidenceRecord,
	parseCareEvidenceRecordForView,
} from '../utils/careEvidenceTask'
import { createQcAdverseUploadHost } from '../utils/qcAdverseUploadHost'
import { nurseTaskSurgeryNote } from '../utils/nurseTaskDisplay'

const props = withDefaults(
	defineProps<{
		show: boolean
		task: NurseTaskItem | null
		wardCode?: string | null
		/** edit=交证完成；view=完成后只读查看 */
		mode?: 'edit' | 'view'
	}>(),
	{ mode: 'edit' },
)

const emit = defineEmits<{
	'update:show': [boolean]
	done: []
}>()

const message = useMessage()
const submitting = ref(false)
const formRef = ref<{
	exportJSON: () => RecordData
	validateAll: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
} | null>(null)

const isView = computed(() => props.mode === 'view')

const emptyConfig: SheetConfigData = {
	code: 'QC_ADVERSE_EVIDENCE',
	name: '完成证据',
	enabled: 1,
	items: [],
}

const config = computed((): SheetConfigData => {
	if (!props.task) return emptyConfig
	const cfg = isView.value
		? parseCareEvidenceConfigForView(props.task)
		: parseCareEvidenceConfig(props.task)
	return cfg || emptyConfig
})

const hasItems = computed(() => (config.value.items?.length ?? 0) > 0)

const initialRecord = computed((): RecordData | null => {
	if (!props.task) return null
	return isView.value
		? parseCareEvidenceRecordForView(props.task)
		: parseCareEvidenceRecord(props.task)
})

const host = computed((): SheetFormHost => createQcAdverseUploadHost(props.wardCode))

const dialogTitle = computed(() => (isView.value ? '查看完成证据' : '完成护理措施'))

watch(
	() => props.show,
	() => {
		formRef.value = null
	},
)

function setShow(v: boolean) {
	emit('update:show', v)
}

async function onPositive(): Promise<boolean> {
	if (isView.value) {
		setShow(false)
		return true
	}
	const row = props.task
	if (!row) return false
	const key = careEvidenceKey(row)
	if (!key) {
		message.error('证据编号缺失')
		return false
	}
	submitting.value = true
	try {
		if (!hasItems.value) {
			message.warning('无证据表单项')
			return false
		}
		const api = formRef.value
		if (!api) {
			message.warning('表单未就绪')
			return false
		}
		const result = await api.validateAll()
		if (!result.valid) {
			const first = Object.values(result.errors).flat()[0]
			message.warning(first || '请完善完成证据')
			return false
		}
		const steps = row.beforeComplete ?? []
		let proofs: { expect: string; value: string }[] | undefined
		if (steps.length > 0) {
			// PC 无摄像头：用步骤 expectedValue 作为 proofs（与列表接口已下发的校验值一致）
			const built: { expect: string; value: string }[] = []
			for (const s of steps) {
				const expect = (s.expect || '').trim()
				const value = (s.expectedValue || '').trim()
				if (!expect || !value) {
					message.error('执行校验值缺失，请至床旁执行完成')
					return false
				}
				built.push({ expect, value })
			}
			proofs = built
		}
		const vo = await completeNurseTask(row.id, {
			evidenceKey: key,
			evidenceData: api.exportJSON() as unknown as Record<string, unknown>,
			...(proofs ? { proofs } : {}),
		})
		// 与高危交证一致：多证据时先关弹窗并刷新，再点一次交下一份（页内不换 key/config）
		if (vo.completed === false) {
			message.success('证据已保存，请再次点执行提交其余证据')
			emit('done')
			setShow(false)
			return true
		}
		message.success('已完成')
		emit('done')
		setShow(false)
		return true
	} catch (e) {
		message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '操作失败')
		return false
	} finally {
		submitting.value = false
	}
}
</script>

<template>
	<NModal
		:show="show"
		preset="dialog"
		:title="dialogTitle"
		:positive-text="isView ? '关闭' : '完成'"
		:negative-text="isView ? undefined : '取消'"
		:loading="submitting"
		style="width: 560px"
		:content-style="{ overflow: 'hidden' }"
		@update:show="setShow"
		@positive-click="onPositive"
	>
		<NScrollbar style="max-height: min(62vh, 560px)">
			<div class="scroll-body">
				<p class="hint">
					{{ task?.title || (isView ? '完成证据' : '请提交完成证据') }}
					<template v-if="task && nurseTaskSurgeryNote(task)"> · {{ nurseTaskSurgeryNote(task) }}</template>
				</p>
				<SheetForm
					v-if="show && hasItems"
					ref="formRef"
					:config="config"
					:record="initialRecord"
					:host="host"
					:interaction-mode="isView ? 'disabled' : 'edit'"
				/>
				<p v-else-if="show && isView" class="hint">暂无已提交的证据</p>
			</div>
		</NScrollbar>
	</NModal>
</template>

<style scoped>
.scroll-body {
	padding-right: 12px;
}
.hint {
	margin: 0 0 12px;
	color: var(--color-text-secondary);
	font-size: 13px;
}
</style>
