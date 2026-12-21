plugins {
	kotlin("jvm")
	kotlin("plugin.spring")
	id("org.springframework.boot")
	id("io.spring.dependency-management")
}

group = "com.ljq"
version = "1.0.0-beta"
description = "nursing"

java {
	sourceCompatibility = JavaVersion.VERSION_25
	targetCompatibility = JavaVersion.VERSION_25
}

repositories {
	maven("https://maven.aliyun.com/repository/public")
	// lijian-asr 的 sherpa-onnx 依赖：复合构建由宿主的仓库解析
	maven("https://jitpack.io")
}

/**
 * 厂家 adapter：不进可执行 jar，仅供 bootRun / test；发布时拷到 dist/his-lib，由 PropertiesLauncher 外置加载。
 */
val hisAdapterRuntime: Configuration = configurations.create("hisAdapterRuntime") {
	isCanBeConsumed = false
	isCanBeResolved = true
	isTransitive = false
}

dependencies {
	implementation("com.ljq:his-api:0.0.1-SNAPSHOT")
	implementation("com.ljq:lijian-asr:0.0.1-SNAPSHOT")
	hisAdapterRuntime("com.ljq:his-mock-adapter:0.0.1-SNAPSHOT")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.springframework.boot:spring-boot-starter-jdbc")
	implementation("org.springframework.boot:spring-boot-starter-security")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.jetbrains.kotlin:kotlin-reflect")
	implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
	// HTTP 层为 Jackson3（tools.jackson）：Kotlin DTO 默认值/空体反序列化需 Kotlin 模块，
	// 否则省略字段或 {} 体即 400（体征/扫码 proofs/质控 start 等曾因此失败）。
	implementation("tools.jackson.module:jackson-module-kotlin")
	implementation("com.ibm.jsonata4java:JSONata4Java:2.5.1")
	implementation("io.jsonwebtoken:jjwt-api:0.12.6")
	runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.6")
	runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.6")
	runtimeOnly("com.mysql:mysql-connector-j")

	testImplementation("org.springframework.boot:spring-boot-starter-test")
	testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
	testImplementation("org.mockito.kotlin:mockito-kotlin:5.4.0")
	// 仓储行为单测：用 H2 真实执行 UPDATE 的 CASE WHEN 守卫（避免只断言 SQL 文本）
	testImplementation("com.h2database:h2")
	testImplementation("com.ljq:his-mock-adapter:0.0.1-SNAPSHOT")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

/** 可执行 fat jar：内嵌 Tomcat，现场只需 JDK + java -jar，不部署外置 Tomcat；Main-Class 用 PropertiesLauncher 以加载同目录 his-lib/ */
tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
	manifest {
		attributes(
			"Main-Class" to "org.springframework.boot.loader.launch.PropertiesLauncher",
		)
	}
}

tasks.findByName("bootWar")?.enabled = false

tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
	classpath += hisAdapterRuntime
	// lijian-asr 原生库（JDK 24+ 必须显式放行）
	jvmArgs("--enable-native-access=ALL-UNNAMED")
	// 本地模型存在时自动启用 ASR；没有模型则保持接口禁用
	val localAsrModel = project.layout.projectDirectory.dir("model/sense-voice").asFile
	if (localAsrModel.resolve("model.int8.onnx").exists()) {
		environment("NURSING_ASR_MODEL_DIR", localAsrModel.absolutePath)
	}
}

kotlin {
	compilerOptions {
		jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
		freeCompilerArgs.addAll(
			"-Xjsr305=strict",
			"-Xannotation-default-target=param-property",
			"-Xemit-jvm-type-annotations",
			"-java-parameters",
		)
	}
}

/**
 * seed 源码集：schema / 演示数据，不进可执行 jar。
 */
sourceSets {
	create("seed") {
		compileClasspath += sourceSets["main"].output
		runtimeClasspath += sourceSets["main"].output
	}
}

configurations["seedImplementation"].extendsFrom(configurations["implementation"])
configurations["seedRuntimeOnly"].extendsFrom(configurations["runtimeOnly"])

tasks.withType<Test>().configureEach {
	useJUnitPlatform()
	jvmArgs("--enable-native-access=ALL-UNNAMED")
}

tasks.named<Test>("test") {
	useJUnitPlatform {
		excludeTags("journey")
	}
}

/**
 * 过程 SQL 只维护 seed；打进 main classpath 供单测 getResource("db/…")。
 * 禁止在 main/resources/db 再留一份过程脚本副本。
 */
tasks.named<ProcessResources>("processResources") {
	from("src/seed/resources/db") {
		include(
			"bed-procedures-mysql.sql",
			"dash-procedures-mysql.sql",
			"label-procedures-mysql.sql",
			"qc-home-procedures-mysql.sql",
			"temp-sheet-procedures-mysql.sql",
		)
		into("db")
	}
}

tasks.register<Test>("journeyTest") {
	group = "verification"
	description = "HIS journey tests"
	testClassesDirs = sourceSets["test"].output.classesDirs
	classpath = sourceSets["test"].runtimeClasspath
	useJUnitPlatform {
		includeTags("journey")
	}
	shouldRunAfter(tasks.named("test"))
}

springBoot {
	mainClass.set("com.ljq.nursing.NursingApplicationKt")
}

tasks.register<Copy>("distHisLib") {
	group = "distribution"
	description = "Copy the adapter jar into build/dist/his-lib for field deploy（瘦 jar；his-api 由主工程提供）"
	from(hisAdapterRuntime)
	into(layout.buildDirectory.dir("dist/his-lib"))
}

tasks.register<Copy>("distNursing") {
	group = "distribution"
	description = "Assemble executable jar + his-lib under build/dist（仅 jar，无 war / 文档）"
	dependsOn(tasks.named("bootJar"), tasks.named("distHisLib"))
	into(layout.buildDirectory.dir("dist"))
	from(tasks.named("bootJar")) {
		into(".")
	}
	doFirst {
		val distDir = layout.buildDirectory.dir("dist").get().asFile
		distDir.listFiles()
			?.filter { it.isFile && (it.extension.equals("war", true) || it.extension.equals("md", true)) }
			?.forEach { it.delete() }
	}
}

fun seedJavaExec(name: String, main: String, description: String, configure: JavaExec.() -> Unit = {}) {
	tasks.register<JavaExec>(name) {
		group = "database"
		this.description = description
		classpath = sourceSets["seed"].runtimeClasspath
		mainClass.set(main)
		dependsOn(tasks.named("seedClasses"))
		// Windows 控制台中文：尽量 UTF-8（仍取决于终端代码页）
		jvmArgs("-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")
		systemProperty("file.encoding", "UTF-8")
		configure()
	}
}

/** 把 -D / -P 同名键转给 seed JVM（JavaExec 默认不继承）。 */
fun JavaExec.forwardSeedProps(vararg keys: String) {
	for (key in keys) {
		val v = System.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
			?: project.findProperty(key)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
		if (v != null) systemProperty(key, v)
	}
}

// —— 建库 / 平台基线（无 Ensure/Patch；改结构用 createSheetTables）——
seedJavaExec(
	"createSheetTables",
	"com.ljq.nursing.seed.CreateSheetTablesKt",
	"DROP+重建当前 seed DDL，再 restorePlatBaseline；默认不含业务；NURSING_RESTORE_BUSINESS=1 才导出并写回业务快照",
)
seedJavaExec(
	"exportPlatBaseline",
	"com.ljq.nursing.seed.ExportPlatBaselineKt",
	"导出平台基线（布局/护理计划/交班/数据维护，除科室与登录记录）→ server/nursing-server/restore/",
) {
	workingDir = rootProject.projectDir.parentFile ?: rootProject.projectDir
}
seedJavaExec(
	"restorePlatBaseline",
	"com.ljq.nursing.seed.RestorePlatBaselineKt",
	"从 server/nursing-server/restore/ 全量覆盖平台基线表",
) {
	workingDir = rootProject.projectDir.parentFile ?: rootProject.projectDir
}
seedJavaExec(
	"restoreBedsideFlowStep",
	"com.ljq.nursing.seed.RestoreBedsideFlowStepKt",
	"仅重灌 restore/lmn_bedside_flow_step.sql（床旁流程步骤/扫码/单步回写标记）",
) {
	workingDir = rootProject.projectDir.parentFile ?: rootProject.projectDir
}
seedJavaExec(
	"migrateApplyStatus",
	"com.ljq.nursing.seed.MigrateApplyStatusKt",
	"his_order 幂等补 apply_status/apply_status_raw 列（检查检验申请展示态）",
)
seedJavaExec(
	"migrateSheetVisibility",
	"com.ljq.nursing.seed.MigrateSheetVisibilityKt",
	"lmn_sheet 幂等补 record_visible/assess_hidden 并回填旧语义；同时清空 SHEET_CATEGORY.reserved1",
)
seedJavaExec(
	"syncSysConfigBaseline",
	"com.ljq.nursing.seed.SyncSysConfigBaselineKt",
	"按种子 upsert 系统配置固定键+TASK 类型；删除 obsoleteFixed / 旧 TASK 键",
)
seedJavaExec(
	"renameCheckPermLabels",
	"com.ljq.nursing.seed.RenameCheckPermLabelsKt",
	"现网改权限展示名：药品核对 / 血袋核对",
)
seedJavaExec(
	"initTransfusionSchema",
	"com.ljq.nursing.seed.InitTransfusionSchema",
	"初始化独立输血表 transfusion/bag/check/event/flow_step（只影响 lmn_blood_*）",
)
seedJavaExec(
	"initSurgerySchema",
	"com.ljq.nursing.seed.InitSurgerySchema",
	"初始化手术台账表 lmn_surgery，并给 lmn_nurse_task 补 surgery_id 关联列（只影响这两处）",
)
seedJavaExec(
	"initCriticalSchema",
	"com.ljq.nursing.seed.InitCriticalSchema",
	"初始化危急值独立表 lmn_critical_value（只影响该表；含 DROP）",
)
seedJavaExec(
	"seedTransfusionSheets",
	"com.ljq.nursing.seed.SeedTransfusionRecordSheetKt",
	"增量覆盖输血记录单 + 输血前评估/中体征/后评估/反应处置文书",
)
seedJavaExec(
	"seedTestSheets",
	"com.ljq.nursing.seed.SeedTestMechanismSheetsKt",
	"增量写入 TEST 类别 + 按功能拆分的机制测试文书（显隐/评分/校验/只读/选项源/媒体，幂等）",
)
seedJavaExec(
	"seedVisibilityUpgrade",
	"com.ljq.nursing.seed.SeedVisibilityUpgradeKt",
	"增量给正式文书(皮试/输血反应/疼痛评估)应用条件显隐，不清空其它文书",
)
seedJavaExec(
	"seedPsychSheets",
	"com.ljq.nursing.seed.SeedPsychSheetsKt",
	"增量写入 PSYCH 类别 + 精神科常用评估量表（NOSIE-30/NGASR/BVC/BPRS-18，幂等）",
)
seedJavaExec(
	"seedCareRules",
	"com.ljq.nursing.seed.SeedCareRulesKt",
	"幂等写入护理措施模板+触发规则+风险标元数据（含 CUSTOM 康复通知规则，不删患者计划/任务实例）",
)
seedJavaExec(
	"lintCareRules",
	"com.ljq.nursing.seed.LintCareRulesKt",
	"扫描 lmn_care_rule 里残留的旧脚本路径（payload./obj./Task./His. 等），发现即失败",
)
seedJavaExec(
	"seedBloodFlowRecordSteps",
	"com.ljq.nursing.seed.SeedBloodFlowRecordStepsKt",
	"存量库补全输血文书节点（PRE_ASSESS/VITAL/POST_ASSESS）与专用出站码（幂等）",
)
seedJavaExec(
	"fixHandModelRules",
	"com.ljq.nursing.seed.FixHandModelRulesKt",
	"把交班模型匹配规则的旧 JSON 对象写法迁移为 JSONata 布尔表达式（幂等）",
)
seedJavaExec(
	"seedHandModelRules",
	"com.ljq.nursing.seed.SeedHandModelRulesKt",
	"重置全院默认匹配规则：护理级别 + 风险标（保留病区自定义规则）",
)
seedJavaExec(
	"seedHandPatientModels",
	"com.ljq.nursing.seed.SeedHandPatientModelsKt",
	"重置交班模型默认文案脚本，并清理已废弃的 risk_tags 字段配置",
)
seedJavaExec(
	"migrateDangerLevel",
	"com.ljq.nursing.seed.MigrateDangerLevelKt",
	"danger_level 统一为 DANGER/SERIOUS/NULL，并补 CHECK 约束（幂等）",
)

// —— 过程安装（不改表）——
seedJavaExec("installAllProcedures", "com.ljq.nursing.seed.InstallAllProceduresKt", "安装/替换全部 nursing 过程（无 DEFINER、不重建表）")
seedJavaExec("installBedProcedures", "com.ljq.nursing.seed.InstallBedProceduresKt", "仅 usp_bed_board_list / usp_bed_visit_by_cure")
seedJavaExec("installTempSheetProcedures", "com.ljq.nursing.seed.InstallTempSheetProceduresKt", "仅 usp_temp_sheet_week")
seedJavaExec("installLabelProcedures", "com.ljq.nursing.seed.InstallLabelProceduresKt", "仅 usp_label_print_list")
seedJavaExec("installDashProcedures", "com.ljq.nursing.seed.InstallDashProceduresKt", "仅大屏假数据过程 usp_fake_dash_*")
seedJavaExec("installQcKpiProcedures", "com.ljq.nursing.seed.InstallQcKpiProceduresKt", "仅质控 KPI 过程")
seedJavaExec("installQcHomeProcedures", "com.ljq.nursing.seed.InstallQcHomeProceduresKt", "仅 usp_qc_home_*")

// —— 清运行时 ——
seedJavaExec(
	"clearBusinessData",
	"com.ljq.nursing.seed.ClearBusinessDataKt",
	"清业务运行时；默认含病人主数据+科室人员；NURSING_KEEP_PATIENT_ORG=1 则保留这两类（衍生业务仍清）",
) {
	// 继承 shell 环境；也支持 -DNURSING_KEEP_PATIENT_ORG=1 / -PNURSING_KEEP_PATIENT_ORG=1
	val keep = (System.getenv("NURSING_KEEP_PATIENT_ORG")
		?: findProperty("NURSING_KEEP_PATIENT_ORG")?.toString()
		?: System.getProperty("NURSING_KEEP_PATIENT_ORG"))
	if (!keep.isNullOrBlank()) {
		systemProperty("NURSING_KEEP_PATIENT_ORG", keep)
		environment("NURSING_KEEP_PATIENT_ORG", keep)
	}
}
seedJavaExec(
	"clearBusinessDataKeepPatientOrg",
	"com.ljq.nursing.seed.ClearBusinessDataKt",
	"清业务运行时；保留病人列表（lmn_patient/lmn_visit）与科室病区及账号，只清衍生业务",
) {
	systemProperty("NURSING_KEEP_PATIENT_ORG", "1")
	environment("NURSING_KEEP_PATIENT_ORG", "1")
}
seedJavaExec(
	"clearHisClinicalRepush",
	"com.ljq.nursing.seed.ClearHisClinicalRepushKt",
	"清可再推的 HIS 临床（含病人/就诊/医嘱/床旁/任务等）；保留科室账号与模板配置",
)
seedJavaExec(
	"clearHisClinicalRepushKeepPatient",
	"com.ljq.nursing.seed.ClearHisClinicalRepushKt",
	"清可再推的 HIS 临床业务；保留已推送病人（patient/visit）与科室病区状态",
) {
	systemProperty("NURSING_KEEP_PATIENT_ORG", "1")
	environment("NURSING_KEEP_PATIENT_ORG", "1")
}
seedJavaExec(
	"clearOrgPatientData",
	"com.ljq.nursing.seed.ClearOrgPatientDataKt",
	"在 clearBusinessData 基础上再清科室/病区与用户 scope",
)
seedJavaExec("clearCareRuntimeData", "com.ljq.nursing.seed.ClearCareRuntimeDataKt", "仅清护理计划实例 + 护理任务")
seedJavaExec("clearNursingQcData", "com.ljq.nursing.seed.ClearNursingQcDataKt", "仅清质控不良/检查/高危/KPI 运行时")
seedJavaExec("clearHisOrderData", "com.ljq.nursing.seed.ClearHisOrderDataKt", "仅清医嘱/发药及相关任务与出入站流水")

// —— 演示业务数据（非平台基线；病人须已由 HIS 入站）——
seedJavaExec("seedTempSheetWeekDemo", "com.ljq.nursing.seed.SeedTempSheetWeekDemoKt", "种 7 天体温单体征（须已有在院就诊）") {
	forwardSeedProps("cureNo", "weekStart")
}
seedJavaExec(
	"seedPatientClinicalDemo",
	"com.ljq.nursing.seed.SeedPatientClinicalDemoKt",
	"种体温单+一般护理记录（默认 W01 张敏近14天；-PpatientName/-PwardCode/-Pdays/-PcureNo）",
) {
	forwardSeedProps("patientName", "wardCode", "wardName", "cureNo", "days", "endDate")
}
seedJavaExec(
	"verifyPatientClinicalDemo",
	"com.ljq.nursing.seed.VerifyPatientClinicalDemoKt",
	"核对 seedPatientClinicalDemo 落库（默认 cureNo=ZY20261012001）",
) {
	forwardSeedProps("cureNo")
}
seedJavaExec("seedQcMixedChecklist", "com.ljq.nursing.seed.SeedQcMixedChecklistKt", "幂等插入演示 MIXED 检查表 CL_WARD_MIXED")
