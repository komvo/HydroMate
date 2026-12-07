FROM eclipse-mosquitto:2.0.22

# A separate executable path avoids matching the host's mosquitto attachment.
# curl: the entrypoint fetches the per-tower passwords from the API (D86).
RUN apk add --no-cache curl \
    && cp /usr/sbin/mosquitto /usr/local/bin/hydromate-mosquitto \
    && chmod 755 /usr/local/bin/hydromate-mosquitto

COPY --chown=1883:1883 --chmod=640 mosquitto.conf /mosquitto/config/mosquitto.conf
COPY --chown=1883:1883 --chmod=640 acl /mosquitto/config/acl
COPY --chmod=755 entrypoint.sh /usr/local/bin/hydromate-mosquitto-entrypoint

USER 1883:1883
ENTRYPOINT ["/usr/local/bin/hydromate-mosquitto-entrypoint"]
CMD ["-c", "/mosquitto/config/mosquitto.conf"]
