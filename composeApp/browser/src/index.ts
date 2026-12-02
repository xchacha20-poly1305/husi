import {openGrpcWeb} from "./grpc-web";
import {createClashSession} from "./clash";
import {createRemoteServerStorage} from "./remote-server-storage";

export async function qrPng(value: string): Promise<string> {
    const {toDataURL} = await import("qrcode");
    return toDataURL(value, {width: 512, margin: 2});
}

export {openGrpcWeb, createClashSession, createRemoteServerStorage};
export default {openGrpcWeb, createClashSession, createRemoteServerStorage, qrPng};
