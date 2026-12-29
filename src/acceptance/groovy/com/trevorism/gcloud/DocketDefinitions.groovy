package com.trevorism.gcloud

this.metaClass.mixin(io.cucumber.groovy.Hooks)
this.metaClass.mixin(io.cucumber.groovy.EN)

String docketBaseUrl = System.getenv("ACCEPTANCE_BASE_URL") ?: "https://docket.project.trevorism.com"

def docketStatus
def docketResponse

def call = { String method, String path, String body, Map<String, String> headers ->
    HttpURLConnection connection = new URL("${docketBaseUrl}${path}").openConnection() as HttpURLConnection
    connection.requestMethod = method
    connection.instanceFollowRedirects = false
    headers.each { String name, String value -> connection.setRequestProperty(name, value) }
    if (body != null) {
        byte[] bytes = body.getBytes("UTF-8")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.doOutput = true
        connection.setFixedLengthStreamingMode(bytes.length)
        connection.outputStream.withStream { it.write(bytes) }
    }
    docketStatus = connection.responseCode
    docketResponse = docketStatus < 400 ? connection.inputStream.text : connection.errorStream?.text
}

When(/someone describes the work item {string}/) { String ref ->
    call("GET", "/api/item?ref=${URLEncoder.encode(ref, "UTF-8")}", null, [:])
}

Then(/the docket refuses it as a bad request that suggests {string}/) { String form ->
    assert docketStatus == 400, "${docketStatus}: ${docketResponse}"
    assert docketResponse.contains(form), docketResponse
}

When(/someone registers {string} without a token/) { String ref ->
    call("POST", "/api/item", """{"ref":"${ref}"}""", [:])
}

Then(/the docket refuses to register it/) { ->
    assert docketStatus in [401, 403], "${docketStatus}: ${docketResponse}"
}

When(/someone asks for the resolution of item {string}/) { String id ->
    call("GET", "/api/item/${id}/resolution", null, [:])
}

Then(/the docket says there is no such item/) { ->
    assert docketStatus == 404, "${docketStatus}: ${docketResponse}"
}

When(/GitHub pings the webhook/) { ->
    call("POST", "/api/webhook/github", '{"zen":"Keep it logically awesome.","hook_id":1}', ["X-GitHub-Event": "ping"])
}

Then(/the docket answers {string}/) { String outcome ->
    assert docketStatus == 200, "${docketStatus}: ${docketResponse}"
    assert docketResponse.contains("\"outcome\":\"${outcome}\""), docketResponse
}

When(/GitHub reports an issue closed on a repository with nothing on the docket/) { ->
    String probe = "trevorism/docket-acceptance-probe-${System.currentTimeMillis()}"
    call("POST", "/api/webhook/github", """{"action":"closed","repository":{"full_name":"${probe}"}}""",
            ["X-GitHub-Event": "issues"])
}

Then(/the docket acknowledges it without nudging attest/) { ->
    assert docketStatus == 200, "${docketStatus}: ${docketResponse}"
    assert docketResponse.contains("nothing on this tracker is on the docket"), docketResponse
    assert docketResponse.contains("\"sent\":false"), docketResponse
}
