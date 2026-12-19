# Remote desktop sessions

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#rdp) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:rdp`** · [Module POM](../../rdp/pom.xml)

Use the Java client for one remote monitor. The connection is asynchronous. Separate the network endpoint from the Windows identity, especially when an application supplies a tunnel.

## Integration
<!-- doc: id=rdp.use kind=task audience=developer -->
<!-- relates: RDP-01 RDP-02 RDP-03 RDP-04 -->

1. Configure `RdpOptions` for the target identity, layout and authentication mechanism. For a local account, select NTLMv2 and the computer name as domain. For a domain deployment, use its configured Kerberos realm and service identity. Keep trust decisions in the owning application.
2. Call `RdpClient.connect` for classic bitmaps or `connectGraphics` for baseline graphics. For AVC profiles, supply a [decoder factory](rdp-h264.md). Keep the returned `RdpSession` and process ordered listener events promptly.
3. Wait for activation before forwarding input. Replace geometry on reactivation and handle submission results. Marshal display updates to the toolkit thread in a custom frontend, or use the [JavaFX adapter](fx-rdp.md).
4. Close the session when the user disconnects. Observe the terminal event before releasing caller-owned resources or opening a fresh session.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| RDP-01 | The tested peer presents an untrusted, wrong-name or expired certificate under the default policy. | The handshake fails before opening a desktop. |
| RDP-02 | Ordinary input fills the queue after pressing a key and a mouse button. | Reserved releases remain admissible and preserve ordering. |
| RDP-03 | An activation changes after input has been dequeued. | Pending input for the old activation cannot start a write to the new desktop. |
| RDP-04 | A completed graphics frame contains a partially clipped surface. | The client presents the clipped result and acknowledges the frame. |

## Implementation
<!-- doc: id=rdp.structure kind=implementation audience=developer -->
<!-- relates: RDP-01 RDP-02 RDP-03 RDP-04 -->

`SecureTransport` negotiates TLS and establishes the peer identity before CredSSP. `SessionConnection` tracks the active desktop and input queue, reserves room for key or button releases and retires stale input. `GraphicsDesktop` composites surfaces and acknowledges completed frames. Classic bitmaps and graphics share the listener contract.

## Operations
<!-- doc: id=rdp.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: RDP-01 RDP-02 RDP-03 RDP-04 -->

For an activation failure, identify the last progress event. Check TCP routing and Windows name independently. If certificate validation fails, verify the endpoint and configured trust with the administrator. Reproduce rendering faults with the same geometry and record which graphics profile was negotiated. Protocol fixtures do not qualify a live Windows environment.

Run `./mvnw -pl rdp -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=rdp.check kind=reference audience=developer -->
<!-- relates: RDP-01 RDP-02 RDP-03 RDP-04 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| RDP-01 | [SecureTransport](../../rdp/src/main/java/de/neitzel/rdp/SecureTransport.java#L112) | [SecureTransportTest](../../rdp/src/test/java/de/neitzel/rdp/SecureTransportTest.java#L93-L100) | Controlled TLS peers. |
| RDP-02 | [SessionConnection](../../rdp/src/main/java/de/neitzel/rdp/SessionConnection.java#L90) | [SessionConnectionTest](../../rdp/src/test/java/de/neitzel/rdp/SessionConnectionTest.java#L62-L94) | Retest against the chosen frontend. |
| RDP-03 | [SessionConnection](../../rdp/src/main/java/de/neitzel/rdp/SessionConnection.java#L243) | [SessionConnectionTest](../../rdp/src/test/java/de/neitzel/rdp/SessionConnectionTest.java#L190-L234) | An already active write can finish on the old share. |
| RDP-04 | [GraphicsDesktop](../../rdp/src/main/java/de/neitzel/rdp/GraphicsDesktop.java#L168) | [GraphicsDesktopTest](../../rdp/src/test/java/de/neitzel/rdp/GraphicsDesktopTest.java#L29-L55) | Baseline graphics profile. |

## Further reading

[Module guide](../../rdp/README.md)
