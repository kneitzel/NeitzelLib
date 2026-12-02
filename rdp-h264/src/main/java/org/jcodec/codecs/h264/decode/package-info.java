/**
 * RDP's JCodec 0.2.5 integration. The slice reader lives alongside JCodec's
 * decoder classes to override the package-private intra prediction hook.
 * Applications use the factory in {@link de.neitzel.rdp.h264.JcodecAvc420}.
 */
package org.jcodec.codecs.h264.decode;
