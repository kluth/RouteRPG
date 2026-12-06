# Offline map download: cancellation acceptance

Scope: [#71](https://github.com/kluth/RouteRPG/issues/71), QA only. The guard does not change established storage or add a replacement flow. Use a disposable QA installation and synthetic routes; do not remove a working Play build.

| Case | Action | Expected result |
|---|---|---|
| MAP-01 | Start download A, then select and download B while A is awaiting the first region. With a controllable adapter, deliver A's delayed create and status callbacks after B starts. | A's event cannot activate its region or update progress. Only B may continue. |
| MAP-02 | During A's active region, cancel its coroutine before its final status is handled. Deliver the duplicate final status afterwards. | A's region is made inactive; A neither publishes another progress update nor starts a second region. |
| MAP-03 | Start a download, then withdraw network access in a test configuration. Check pending region creation and the interval just before a final-status callback separately. | After the permission change has been applied, a stale callback cannot advance the request. Already-started SDK work may be stopped asynchronously. |
| MAP-04 | Open a previously complete package in airplane mode after an interrupted new download. | The original route and maps still render on the synthetic path. Test map rendering separately from the visible “ready” label; the label is not evidence of full map coverage. |

Record device and app version, exact steps and observations. A CI build verifies compilation and unrelated regressions but does not execute these native test cases. Do not treat this QA branch as an eligible Core release.
