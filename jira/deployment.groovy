import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.net.HttpURLConnection
import java.net.URL

// ─────────────────────────────────────────────
// 📌 Jira 및 Bitbucket 관련 유틸 함수
// ─────────────────────────────────────────────

def fetchIssueData(String issueKey) {
    try {
        def response = get("/rest/api/3/issue/${issueKey}")
            .header("Content-Type", "application/json")
            .asString()

        if (response.status != 200) {
            println "[ERROR] 이슈 데이터 조회 실패: ${response.status} (${issueKey})"
            return null
        }

        def data = new groovy.json.JsonSlurper().parseText(response.body)

        def modelValue = ""
        def modelField = data.fields?.customfield_11629?.value
        if (modelField instanceof List && !modelField.isEmpty()) {
            modelValue = modelField[0]
        }

        def rawPhase = data.fields?.customfield_11634
        println "[DEBUG] 이슈 ${issueKey}의 customfield_11634 (Test Phase) 원본 값: ${JsonOutput.toJson(rawPhase)}"


        return [
            summary: data.fields?.summary ?: "",
            url    : data.fields?.customfield_12142 ?: "",
            target : data.fields?.customfield_12407?.value ?: "",
            model  : modelValue,
            phase  : data.fields?.customfield_11634?.value ?: "",
            step   : data.fields?.customfield_11630?.value ?: "",
            deployftp   : data.fields?.customfield_13035?.value ?: "",
            updated: data.fields?.updated ?: "",
            trissuekey: data.fields?.customfield_13132 ?: ""
        ]
    } catch (Exception e) {
        println "[ERROR] 이슈 데이터 처리 실패: ${e.message}"
        return null
    }
}

def getSubTaskKeys(String parentKey) {
    try {
        def response = get("/rest/api/3/issue/${parentKey}")
            .header("Content-Type", "application/json")
            .asString()

        if (response.status != 200) {
            println "[ERROR] 하위 이슈 조회 실패 (${parentKey}): ${response.status}"
            return []
        }

        def subtasks = new JsonSlurper().parseText(response.body).fields?.subtasks
        return subtasks?.collect { it.key } ?: []
    } catch (Exception e) {
        println "[ERROR] 하위 이슈 처리 실패: ${e.message}"
        return []
    }
}

def transitionIssueStatus(String issueKey, String transitionId) {
    try {
        def response = post("/rest/api/3/issue/${issueKey}/transitions")
            .header("Content-Type", "application/json")
            .body([transition: [id: transitionId]])
            .asString()

        if (response.status in [200, 204]) {
            println "[INFO] 이슈 상태 전환 완료: ${issueKey} -> ${transitionId}"
            return true
        } else {
            println "[ERROR] 상태 전환 실패: ${response.status} - ${response.body}"
            return false
        }
    } catch (Exception e) {
        println "[ERROR] 상태 전환 예외: ${e.message}"
        return false
    }
}

// def triggerPipeline(String issueKey, String mainKey, String pipelineURL, String summary, String targetSW) {
//     def selector = (targetSW == "Installer") ? "installer" : "prod"

//     def variables = [
//         [key: "JIRA_ISSUE_KEY", value: issueKey],
//         [key: "JIRA_MAIN_ISSUE_KEY", value: issue.key],
//         [key: "JIRA_SW_TYPE", value: summary]
//     ]

//     //if (targetSW == "Installer") {
//         def detail = fetchIssueData(mainKey)
//         if (detail) {
//             variables += [
//                 [key: "JIRA_MODEL", value: detail.model],
//                 [key: "JIRA_TEST_PHASE", value: detail.phase],
//                 [key: "JIRA_TEST_STEP", value: detail.step]
//             ]
//         }
//     //}

//     def payload = [
//         target: [
//             ref_type: "branch",
//             type: "pipeline_ref_target",
//             ref_name: "main",
//             selector: [type: "custom", pattern: selector]
//         ],
//         variables: variables
//     ]

//     def token = "Bearer ${BITBUCKET_TOKEN}"  // 제거됨
//     def conn = new URL(pipelineURL).openConnection() as HttpURLConnection

//     conn.with {
//         requestMethod = "POST"
//         setRequestProperty("Authorization", token)
//         setRequestProperty("Accept", "application/json")
//         setRequestProperty("Content-Type", "application/json")
//         doOutput = true
//         outputStream.write(JsonOutput.toJson(payload).bytes)
//     }

//     def responseCode = conn.responseCode
//     def responseBody = conn.inputStream.text

//     println "[DEBUG] Pipeline 요청: ${pipelineURL}"
//     println "[DEBUG] 응답 코드: ${responseCode}"
//     println "[DEBUG] 응답 내용: ${responseBody}"

//     if (!(responseCode in [200, 201, 202])) {
//         throw new Exception("Pipeline 트리거 실패: ${responseCode}")
//     }

//     return responseCode
// }

def triggerPipeline(String issueKey, String mainKey, String pipelineURL, String summary, String targetSW) {
    def selector = (targetSW == "Installer") ? "installer" : "prod"
    def detail = fetchIssueData(mainKey)

    def token = "Bearer ${GITHUB_TOKEN}"  // TODO: ScriptRunner 변수로 이전
    def payload

    if (pipelineURL.contains("github.com")) {
        println "[DEBUG] GitHub Actions 요청 감지"

        def inputs = [
            JIRA_ISSUE_KEY     : issueKey,
            JIRA_MAIN_ISSUE_KEY: mainKey,
            JIRA_SW_TYPE       : summary
        ]
        if (detail?.phase)  inputs.JIRA_TEST_PHASE = detail.phase
        if (detail?.step)   inputs.JIRA_TEST_STEP = detail.step
        inputs.JIRA_MODEL = JsonOutput.toJson(detail ?: [:])
        //if (detail?.deployftp)   inputs.JIRA_FTP_DEPLOYMENT = detail.deployftp
        //if (detail?.trissuekey)   inputs.JIRA_TR_ISSUE_KEY = detail.trissuekey
        payload = [
            ref: "main",
            inputs: inputs
        ]
    } else if (pipelineURL.contains("bitbucket.org")) {
        // Bitbucket은 더 이상 사용하지 않음 — GitHub으로 전환 완료
        println "[DEBUG] Bitbucket 요청 감지"

        def variables = [
            [key: "JIRA_ISSUE_KEY", value: issueKey],
            [key: "JIRA_MAIN_ISSUE_KEY", value: mainKey],
            [key: "JIRA_SW_TYPE", value: summary]
        ]
        if (detail) {
            variables += [
                [key: "JIRA_MODEL", value: detail.model],
                [key: "JIRA_TEST_PHASE", value: detail.phase],
                [key: "JIRA_TEST_STEP", value: detail.step]
            ]
        }

        payload = [
            target: [
                ref_type: "branch",
                type: "pipeline_ref_target",
                ref_name: "main",
                selector: [type: "custom", pattern: selector]
            ],
            variables: variables
        ]
    } else {
        throw new Exception("지원되지 않는 pipeline 도메인: ${pipelineURL}")
    }

    def conn = new URL(pipelineURL).openConnection() as HttpURLConnection
    conn.with {
        requestMethod = "POST"
        setRequestProperty("Authorization", token)
        setRequestProperty("Accept", "application/json")
        if (pipelineURL.contains("github.com")) {
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        setRequestProperty("Content-Type", "application/json")
        doOutput = true
        outputStream.write(JsonOutput.toJson(payload).bytes)
    }

    def responseCode = conn.responseCode
    def responseBody = conn.inputStream.text

    println "[DEBUG] Pipeline 요청: ${pipelineURL}"
    println "[DEBUG] 응답 코드: ${responseCode}"
    println "[DEBUG] 응답 내용: ${responseBody}"

    if (!(responseCode in [200, 201, 202, 204])) {
        throw new Exception("Pipeline 트리거 실패: ${responseCode}")
    }

    return responseCode
}

// ─────────────────────────────────────────────
// 📌 메인 로직
// ─────────────────────────────────────────────

def transitionID = "11"
def issueKey = issue.key
def parentData = fetchIssueData(issueKey)

if (!parentData) {
    println "[ERROR] 상위 이슈 정보 조회 실패"
    return
}

def targetSWValues = []
def rawTarget = parentData.target

if (rawTarget instanceof List) {
    targetSWValues = rawTarget*.toString()
} else if (rawTarget) {
    targetSWValues = [rawTarget.toString()]
}

println "[INFO] 상위 이슈: ${issueKey}, Target S/W: ${targetSWValues}"

def subtaskKeys = getSubTaskKeys(issueKey)
def installerTriggered = false

subtaskKeys.each { subKey ->
    def subData = fetchIssueData(subKey)
    if (!subData) return

    def moduleName = subData.summary.toLowerCase()
    def pipelineURL = subData.url

    if (!pipelineURL) {
        println "[SKIP] Pipeline URL 없음 (${subKey})"
        return
    }

    // Installer가 선택된 경우 → 단 1회 실행
    if (targetSWValues.contains("Installer")) {
        if (!installerTriggered) {
            println "[INFO] Installer 실행: ${subKey}"
            def result = triggerPipeline(issueKey, issueKey, pipelineURL, "Installer", "Installer")
            def isSuccessful = (pipelineURL.contains("github.com") && result in [200, 201, 202, 204]) ||
                               (pipelineURL.contains("bitbucket.org") && result in [200, 201, 202])
            if (isSuccessful) {
                transitionIssueStatus(issueKey, transitionID)
            }
            installerTriggered = true
        } else {
            println "[SKIP] Installer Pipeline 이미 실행됨"
        }
        return
    }

    def shouldTrigger = targetSWValues.contains("ALL") ||
        targetSWValues.any { selected -> moduleName.contains(selected.toLowerCase()) }

    if (shouldTrigger) {
        println "[INFO] Pipeline 실행 대상 모듈: ${subKey}"
        def result = triggerPipeline(subKey, issueKey, pipelineURL, subData.summary, targetSWValues.join(','))
        def isSuccessful = (pipelineURL.contains("github.com") && result in [200, 201, 202, 204]) ||
                           (pipelineURL.contains("bitbucket.org") && result in [200, 201, 202])
        if (isSuccessful) {
            transitionIssueStatus(issueKey, transitionID)
        }
    } else {
        println "[SKIP] 모듈명과 일치하지 않음: ${moduleName}"
    }
}