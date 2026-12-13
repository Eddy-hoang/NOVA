"""Send local Wi-Fi settings to the robot's UART console."""

import argparse
import getpass
import time

import serial


def uart_arg(value, limit):
    if not 0 < len(value.encode()) <= limit or not value.isprintable() or '"' in value:
        raise ValueError("Gia tri qua dai, rong, hoac chua ky tu UART khong ho tro.")
    return f'"{value}"'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("backend", help="Backend LAN URL including /api/v1")
    parser.add_argument("--port", default="COM11")
    args = parser.parse_args()
    url = uart_arg(args.backend, 127)
    port = serial.Serial(port=None, baudrate=115200, timeout=0.3)
    port.port = args.port
    port.dtr = port.rts = False
    with port:
        ssid = uart_arg(input("Ten Wi-Fi: "), 32)
        password = uart_arg(getpass.getpass("Mat khau Wi-Fi (an khi go): "), 64)
        port.reset_input_buffer()
        port.write(f'wifi {ssid} {password} {url}\r\n'.encode())
        deadline = time.monotonic() + 30
        while time.monotonic() < deadline:
            port.write(b'diag\r\n')
            until = time.monotonic() + 3
            while time.monotonic() < until:
                line = port.readline().decode(errors="replace")
                if "DIAG state=" in line and f"backend={args.backend}" in line.split():
                    online = "wifi=1" in line.split()
                    websocket = "ws=1" in line.split()
                    print(f"Da luu dia chi backend. wifi={int(online)} ws={int(websocket)}")
                    if online and websocket:
                        return
        raise SystemExit("Chua xac minh duoc ket noi. COM da duoc nha.")


if __name__ == "__main__":
    try:
        main()
    except (serial.SerialException, ValueError) as error:
        raise SystemExit(str(error))
